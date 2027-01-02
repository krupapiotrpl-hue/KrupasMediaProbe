package pl.krupapiotr.mediaprobe;

import android.Manifest;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothGatt;
import android.bluetooth.BluetoothGattCallback;
import android.bluetooth.BluetoothGattCharacteristic;
import android.bluetooth.BluetoothGattService;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothProfile;
import android.bluetooth.le.BluetoothLeScanner;
import android.bluetooth.le.ScanCallback;
import android.bluetooth.le.ScanResult;
import android.bluetooth.le.ScanFilter;
import android.bluetooth.le.ScanSettings;
import android.os.ParcelUuid;
import java.util.Arrays;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.Iterator;
import java.util.UUID;

/** Self-healing BLE GATT client, independent of FM/MP3 routing. */
final class BleDisplayClient {
    private static final String NAME="ZAFIRA-DISPLAY";
    private static final String TELEMETRY_NAME="ZAFIRA-TELEMETRY";
    private static final UUID TELEMETRY_SERVICE=UUID.fromString("6fbd1001-7c40-4a16-93c5-6c0c70696f74");
    private static final UUID TELEMETRY_CHAR=UUID.fromString("6fbd0003-7c40-4a16-93c5-6c0c70696f74");
    private BluetoothGattCharacteristic telemetry;
    private Runnable telemetryTask, telemetryTimeout;
    private boolean readingTelemetry, rediscoveringTelemetry;
    private long nextTelemetryRecoveryAt, lastRecoveryReconnect=-120000L;
    private int telemetryRecoveryAttempts, telemetryReadErrors, telemetryFrames, consecutiveReadErrors;
    private boolean forceScan;
    private Runnable rediscoveryTimeout;
    private long offSince=-1L, previousTelemetryAt=-1L;
    private static final java.util.regex.Pattern TELEMETRY_FORMAT=java.util.regex.Pattern.compile("M=([01US]);T=(--|-?[0-9]{1,3});Q=([012])");
    private static final UUID SERVICE=UUID.fromString("6fbd0001-7c40-4a16-93c5-6c0c70696f74");
    private static final UUID CHAR=UUID.fromString("6fbd0002-7c40-4a16-93c5-6c0c70696f74");
    private final Context context;
    private final Handler h=new Handler(Looper.getMainLooper());
    private final ArrayDeque<String> queue=new ArrayDeque<>();
    private BluetoothLeScanner scanner;
    private BluetoothGatt gatt;
    private BluetoothGattCharacteristic write;
    private boolean running, scanning, ready, busy;
    private int writeType=BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT;
    private long startedConnect;
    private long readStarted, lastTelemetryPoll;
    private boolean cachedAttempt;
    private String candidateAddress;
    private int negotiatedMtu=23;
    private boolean servicesRequested;
    private int failures, scanFailures;
    private String status="STOP";
    private Runnable retryTask,timeoutTask;
    private long lastAttemptAt=-30000L;
    private long retryDueElapsed, lastHealthCheck=-30000L;
    private static final long MIN_ATTEMPT_GAP_MS=2500L;
    private final Runnable notifyReady;

    BleDisplayClient(Context c,Runnable onReady) {context=c.getApplicationContext();notifyReady=onReady;}
    String status(){return status;}
    int fmPayloadBudget(){return Math.min(384,Math.max(20,negotiatedMtu-3))-3;}
    boolean ready(){return ready && write!=null;} // Only the legacy write channel is ready for media TX.

    private boolean has(String permission){return Build.VERSION.SDK_INT<23||context.checkSelfPermission(permission)==PackageManager.PERMISSION_GRANTED;}
    private boolean permitted(){
        if(Build.VERSION.SDK_INT>=31 && context.getApplicationInfo().targetSdkVersion>=31)return has(Manifest.permission.BLUETOOTH_SCAN)&&has(Manifest.permission.BLUETOOTH_CONNECT);
        return has(Manifest.permission.ACCESS_FINE_LOCATION);
    }
    private void log(String s){status=s;context.getSharedPreferences("krupas_diag",0).edit().putString("ble",s).apply();}
    void start(){
        if(running)return;
        running=true;failures=0;
        telemetryRecoveryAttempts=telemetryReadErrors=telemetryFrames=consecutiveReadErrors=0;
        context.getSharedPreferences("krupas_diag",0).edit().putInt("telemetry_recovery_count",0)
            .putInt("telemetry_read_errors",0).putInt("telemetry_frames",0)
            .putString("telemetry_recovery","START").putString("telemetry_read_result","OCZEKIWANIE")
            .remove("telemetry_gatt").apply();
        attempt();
    }
    // Wake/manual start share the same recovery path. Never interrupt a healthy link.
    void resume(){
        if(!running){start();return;}
        if(ready){
            try{
                BluetoothManager mgr=(BluetoothManager)context.getSystemService(Context.BLUETOOTH_SERVICE);
                if(mgr!=null && gatt!=null && mgr.getConnectionState(gatt.getDevice(),BluetoothProfile.GATT)==BluetoothProfile.STATE_CONNECTED){
                    if(telemetry!=null){
                        long now=SystemClock.elapsedRealtime();
                        if(readingTelemetry && now-readStarted>6000L){fail("TELEMETRY STALE READ");return;}
                        if(!readingTelemetry && now-lastTelemetryPoll>3000L){if(telemetryTask!=null)h.removeCallbacks(telemetryTask);pollTelemetry();}
                    }
                    return;
                }
            }catch(Exception ignored){}
            fail("BLE WAKE - UTRATA GATT");
        }
        long now=SystemClock.elapsedRealtime();
        // Handler delays use uptime, so after deep sleep a stale operation can
        // still look active even though its real-world timeout has passed.
        if(scanning && now-lastAttemptAt>=9000L){fail("BLE WAKE - STARY SKAN");return;}
        if(gatt!=null && now-startedConnect>=11000L){fail("BLE WAKE - STARY GATT");return;}
        if(scanning || gatt!=null)return;
        if(retryTask!=null && now<retryDueElapsed)return;
        if(retryTask!=null){h.removeCallbacks(retryTask);retryTask=null;}
        long wait=MIN_ATTEMPT_GAP_MS-(now-lastAttemptAt);
        if(wait<=0L)attempt(); else retry((int)wait);
    }
    // Expedite pending retry on real hardware wake, never interrupt healthy GATT.
    void wake(){
        if(running && !ready && !scanning && gatt==null && retryTask!=null){
            h.removeCallbacks(retryTask);
            retryTask=null;
        }
        resume();
    }
    void stop(){running=false; cancelTasks(); stopScan(); cleanup(); queue.clear(); log("STOP");}
    private void cancelTasks(){if(retryTask!=null)h.removeCallbacks(retryTask);if(timeoutTask!=null)h.removeCallbacks(timeoutTask);retryTask=null;timeoutTask=null;}
    private void attempt(){
        if(!running)return;
        cancelTasks();stopScan();cleanup();
        lastAttemptAt=SystemClock.elapsedRealtime();
        if(!permitted()){log("BRAK UPRAWNIEŃ BLE"); retry(10000);return;}
        BluetoothManager mgr=(BluetoothManager)context.getSystemService(Context.BLUETOOTH_SERVICE);
        BluetoothAdapter adapter=mgr==null?null:mgr.getAdapter();
        if(adapter==null || !adapter.isEnabled()){log("BLUETOOTH WYŁĄCZONY"); retry(6000);return;}
        try{
            // Try a previously verified peer first, but never loop on a stale/random MAC.
            String address=context.getSharedPreferences("krupas_config",0).getString("verified_ble_peer", "");
            cachedAttempt=!forceScan && BleRecoveryPolicy.useCached(failures, BluetoothAdapter.checkBluetoothAddress(address));
            forceScan=false;
            if(cachedAttempt){
                log("BLE ZAPAMIĘTANY PEER");
                connect(adapter.getRemoteDevice(address));
                return;
            }
            scanner=adapter.getBluetoothLeScanner();
            if(scanner==null){log("BRAK SKANERA BLE");retry(6000);return;}
            // First pass: filtered scan still works with the K706 screen asleep.
            // If ESP is not found, alternate with an unfiltered foreground scan:
            // some Android stacks omit its name/service UUID from the first packet.
            boolean broad=BleRecoveryPolicy.broadScan(failures, scanFailures, BluetoothAdapter.checkBluetoothAddress(address));
            scanning=true;log("SZUKAM ZAFIRA-DISPLAY / TELEMETRY / "+(broad?"PEŁNY":"FILTROWANY"));
            ScanSettings settings=new ScanSettings.Builder()
                    .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build();
            if(broad)scanner.startScan(null,settings,scanCallback);
            else scanner.startScan(Arrays.asList(
                    new ScanFilter.Builder().setDeviceName(NAME).build(),
                    new ScanFilter.Builder().setServiceUuid(new ParcelUuid(SERVICE)).build(),
                    new ScanFilter.Builder().setDeviceName(TELEMETRY_NAME).build(),
                    new ScanFilter.Builder().setServiceUuid(new ParcelUuid(TELEMETRY_SERVICE)).build()),
                    settings,scanCallback);
            timeoutTask=()->{if(scanning){stopScan();fail("SKANOWANIE - BRAK ESP");}};
            h.postDelayed(timeoutTask,8500);
        }catch(SecurityException ex){fail("BRAK UPRAWNIEŃ "+ex.getMessage());}
        catch(Exception ex){fail("SCAN: "+ex.getClass().getSimpleName());}
    }
    private void stopScan(){
        if(!scanning)return;
        scanning=false;
        try{if(scanner!=null)scanner.stopScan(scanCallback);}catch(Exception ignored){}
    }
    // Android delivers ScanCallback on Binder threads. Serialize BLE state changes
    // on the main Handler, as for the GATT callbacks, to avoid scan/timeout races.
    private final ScanCallback scanCallback=new ScanCallback(){
        @Override public void onScanResult(int callbackType,ScanResult result){
            h.post(()->acceptScanResult(result));
        }
        @Override public void onScanFailed(int errorCode){
            h.post(()->{if(scanning){stopScan();fail("SCAN ERROR "+errorCode);}});
        }
    };
    private void acceptScanResult(ScanResult result){
        if(!running||!scanning||result==null)return;
        String n="";
        try{
            if(result.getScanRecord()!=null)n=result.getScanRecord().getDeviceName();
            if((n==null||n.isEmpty())&&result.getDevice()!=null)n=result.getDevice().getName();
        }catch(SecurityException ignored){}
        boolean matchingService=false;
        if(result.getScanRecord()!=null && result.getScanRecord().getServiceUuids()!=null){
            for(ParcelUuid id:result.getScanRecord().getServiceUuids()){
                if(SERVICE.equals(id.getUuid())||TELEMETRY_SERVICE.equals(id.getUuid())){matchingService=true;break;}
            }
        }
        if((n!=null && (NAME.equalsIgnoreCase(n.trim())||TELEMETRY_NAME.equalsIgnoreCase(n.trim())))||matchingService){
            BluetoothDevice device=result.getDevice();
            if(device==null)return;
            stopScan();
            if(timeoutTask!=null)h.removeCallbacks(timeoutTask);
            connect(device);
        }
    }
    private void connect(BluetoothDevice device){
        if(!running)return;
        candidateAddress=device.getAddress();
        log(cachedAttempt?"ŁĄCZĘ GATT / CACHE":"ŁĄCZĘ GATT / SCAN");startedConnect=SystemClock.elapsedRealtime();servicesRequested=false;negotiatedMtu=23;
        try{
            gatt=device.connectGatt(context,false,gattCallback,BluetoothDevice.TRANSPORT_LE);
            if(gatt==null){fail("GATT NULL");return;}
            timeoutTask=()->{if(!ready)fail("TIMEOUT GATT");};
            h.postDelayed(timeoutTask,cachedAttempt?9000:12000);
        }catch(Exception ex){fail("GATT: "+ex.getClass().getSimpleName());}
    }
    private final BluetoothGattCallback gattCallback=new BluetoothGattCallback(){
        @Override public void onConnectionStateChange(BluetoothGatt source,int status,int newState){
            h.post(()->{
                if(source!=gatt){safeClose(source);return;}
                if(!running){cleanup();return;}
                if(status!=BluetoothGatt.GATT_SUCCESS){fail("GATT STATUS "+status);return;}
                if(newState==BluetoothProfile.STATE_CONNECTED){
                    log("GATT POŁĄCZONY - NEGOCJACJA MTU");
                    try {
                        if(!source.requestMtu(185)){discover(source);}
                        else h.postDelayed(()->{if(source==gatt&&!servicesRequested)discover(source);},2000);
                    } catch(Exception ex){discover(source);}
                }else if(newState==BluetoothProfile.STATE_DISCONNECTED){fail("GATT ROZŁĄCZONY");}
            });
        }
        @Override public void onMtuChanged(BluetoothGatt source,int mtu,int status){ h.post(()->{
            if(source!=gatt||!running)return;
            if(status==BluetoothGatt.GATT_SUCCESS)negotiatedMtu=mtu;
            discover(source);
        });}
        @Override public void onServicesDiscovered(BluetoothGatt source,int status){h.post(()->{
            if(source!=gatt||!running)return;
            boolean wasRecovery=rediscoveringTelemetry;
            rediscoveringTelemetry=false;
            if(rediscoveryTimeout!=null)h.removeCallbacks(rediscoveryTimeout);
            rediscoveryTimeout=null;
            if(status!=BluetoothGatt.GATT_SUCCESS){
                if(wasRecovery && ready && write!=null){
                    recoveryEvent("DISCOVERY ERROR "+status);
                    nextTelemetryRecoveryAt=SystemClock.elapsedRealtime()+TelemetryRecoveryPolicy.RETRY_MS;
                    sendNext();return;
                }
                fail("DISCOVERY "+status);return;
            }
            recordGattServices(source);
            BluetoothGattService ts=source.getService(TELEMETRY_SERVICE);
            BluetoothGattService ds=source.getService(SERVICE);
            telemetry=ts==null?null:ts.getCharacteristic(TELEMETRY_CHAR);
            // Some firmware exposes the read characteristic inside the display service.
            if(telemetry==null && ds!=null)telemetry=ds.getCharacteristic(TELEMETRY_CHAR);
            if(telemetry!=null && (telemetry.getProperties() & BluetoothGattCharacteristic.PROPERTY_READ)==0)telemetry=null;
            write=ds==null?null:ds.getCharacteristic(CHAR);
            if(write!=null){
                int properties=write.getProperties();
                if((properties & BluetoothGattCharacteristic.PROPERTY_WRITE)!=0)
                    writeType=BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT;
                else if((properties & BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE)!=0)
                    writeType=BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE;
                else write=null;
            }
            if(write==null && telemetry==null){fail("BRAK USŁUGI DISPLAY / TELEMETRII");return;}
            if(TelemetryRecoveryPolicy.keepDisplayOnly(write!=null,telemetry!=null)) {
                recoveryEvent("BRAK READ / TRYB DISPLAY ONLY / BEZ ROZLACZANIA");
            } else if(wasRecovery) recoveryEvent(telemetry==null?"REDISCOVERY: NADAL BRAK READ":"REDISCOVERY: ODNALEZIONO READ");
            nextTelemetryRecoveryAt=SystemClock.elapsedRealtime()+(wasRecovery?TelemetryRecoveryPolicy.RETRY_MS:TelemetryRecoveryPolicy.INITIAL_MS);
            if(timeoutTask!=null)h.removeCallbacks(timeoutTask);
            rememberPeer();
            failures=0;scanFailures=0;ready=true;busy=false;
            if(!wasRecovery)queue.clear();
            lastTelemetryPoll=0L;
            String mode=write==null?"READ ONLY":telemetry==null?"DISPLAY / BRAK USŁUGI TELEMETRII":"DISPLAY + TELEMETRIA";
            context.getSharedPreferences("krupas_diag",0).edit().putString("telemetry_mode",mode).apply();
            if(write!=null){
                log("BLE OK ZAFIRA-DISPLAY / WRITE="+(writeType==1?"NO_RESPONSE":"DEFAULT"));
                if(!wasRecovery)notifyReady.run();
            }else log("BLE OK ZAFIRA-TELEMETRY / READ ONLY");
            if(telemetry!=null)pollTelemetry();
            sendNext();
        });}
        @Override public void onCharacteristicRead(BluetoothGatt source,BluetoothGattCharacteristic ch,int status){
            byte[] value=ch.getValue();
            final byte[] copy=value==null?null:value.clone();
            h.post(()->acceptTelemetry(source,ch,copy,status));
        }
        @Override public void onCharacteristicRead(BluetoothGatt source,BluetoothGattCharacteristic ch,byte[] value,int status){
            final byte[] copy=value==null?null:value.clone();
            h.post(()->acceptTelemetry(source,ch,copy,status));
        }
        @Override public void onCharacteristicWrite(BluetoothGatt source,BluetoothGattCharacteristic ch,int status){h.post(()->{
            if(source!=gatt || !ready)return;
            if(writeType==BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE)return; // locally paced
            busy=false;
            if(status==BluetoothGatt.GATT_SUCCESS){
                if(!queue.isEmpty()){
                    String sent=queue.pollFirst();
                    context.getSharedPreferences("krupas_diag",0).edit()
                        .putString("last_tx_ack",sent.startsWith("PHONE:")&&!sent.equals("PHONE:OFF")?"PHONE (GATT OK)":sent+" (GATT OK)").apply();
                }
                sendNext();
            }
            else fail("BLE WRITE STATUS "+status);
        });}
    };
    private void recordGattServices(BluetoothGatt source){
        StringBuilder list=new StringBuilder();
        for(BluetoothGattService service:source.getServices()){
            if(list.length()>0)list.append(" | ");
            list.append(service.getUuid()).append(":");
            for(BluetoothGattCharacteristic ch:service.getCharacteristics())
                list.append(" ").append(ch.getUuid()).append("(0x").append(Integer.toHexString(ch.getProperties())).append(")");
        }
        context.getSharedPreferences("krupas_diag",0).edit().putString("telemetry_gatt",list.toString()).apply();
    }
    private void recoveryEvent(String message){
        context.getSharedPreferences("krupas_diag",0).edit().putString("telemetry_recovery",message)
            .putInt("telemetry_recovery_count",telemetryRecoveryAttempts).apply();
        AccessHealth.event(context,"BLE TELEMETRY "+message);
    }
    private void recoverMissingTelemetry(long now){
        if(TelemetryRecoveryPolicy.keepDisplayOnly(write!=null,telemetry!=null))return;
        if(!TelemetryRecoveryPolicy.due(now,nextTelemetryRecoveryAt,ready,telemetry!=null,busy,readingTelemetry,rediscoveringTelemetry,queue.isEmpty()) || gatt==null)return;
        telemetryRecoveryAttempts++;
        nextTelemetryRecoveryAt=now+TelemetryRecoveryPolicy.RETRY_MS;
        // A periodic reconnect is a fallback, not a tight retry loop. Never
        // discard pending media/phone writes; skip the remembered peer once.
        if(telemetryRecoveryAttempts%3==0 && now-lastRecoveryReconnect>=TelemetryRecoveryPolicy.RECONNECT_MS){
            lastRecoveryReconnect=now;forceScan=true;
            recoveryEvent("BRAK READ / KONTROLOWANE PONOWNE POLACZENIE");
            fail("TELEMETRY SERVICE RECOVERY");return;
        }
        rediscoveringTelemetry=true;
        final BluetoothGatt current=gatt;
        recoveryEvent("PONOWNE WYKRYWANIE USLUG GATT");
        try{
            if(!current.discoverServices()){
                rediscoveringTelemetry=false;recoveryEvent("REDISCOVERY FALSE");sendNext();return;
            }
            rediscoveryTimeout=()->{if(gatt==current && rediscoveringTelemetry){recoveryEvent("REDISCOVERY TIMEOUT");fail("TELEMETRY DISCOVERY TIMEOUT");}};
            h.postDelayed(rediscoveryTimeout,6000);
        }catch(Exception ex){
            rediscoveringTelemetry=false;recoveryEvent("REDISCOVERY "+ex.getClass().getSimpleName());sendNext();
        }
    }
    private void rememberPeer(){
        if(BluetoothAdapter.checkBluetoothAddress(candidateAddress))context.getSharedPreferences("krupas_config",0).edit().putString("verified_ble_peer",candidateAddress).apply();
    }
    private void pollTelemetry(){
        if(!running||!ready||gatt==null||telemetry==null||readingTelemetry)return;
        // Android GATT accepts only one operation at a time.
        if(busy){
            telemetryTask=this::pollTelemetry;
            h.postDelayed(telemetryTask,300);
            return;
        }
        try{
            readingTelemetry=true;
            readStarted=lastTelemetryPoll=SystemClock.elapsedRealtime();
            if(!gatt.readCharacteristic(telemetry)){fail("TELEMETRY READ FALSE");return;}
            final BluetoothGatt current=gatt;
            telemetryTimeout=()->{if(gatt==current&&readingTelemetry)fail("TELEMETRY READ TIMEOUT");};
            h.postDelayed(telemetryTimeout,4000);
        }catch(Exception ex){fail("TELEMETRY READ "+ex.getClass().getSimpleName());}
    }
    private void acceptTelemetry(BluetoothGatt source,BluetoothGattCharacteristic ch,byte[] value,int status){
        if(!running||source!=gatt||!ready||telemetry==null||!readingTelemetry||!TELEMETRY_CHAR.equals(ch.getUuid()))return;
        readingTelemetry=false;
        if(telemetryTimeout!=null)h.removeCallbacks(telemetryTimeout);
        telemetryTimeout=null;
        if(status!=BluetoothGatt.GATT_SUCCESS||value==null){
            telemetryReadErrors++;consecutiveReadErrors++;
            context.getSharedPreferences("krupas_diag",0).edit().putInt("telemetry_read_errors",telemetryReadErrors).putString("telemetry_read_result","GATT ERROR "+status).apply();
            if(write==null){fail("TELEMETRY GATT "+status);return;}
            long errorNow=SystemClock.elapsedRealtime();
            if(consecutiveReadErrors>=3 && queue.isEmpty() && errorNow-lastRecoveryReconnect>=TelemetryRecoveryPolicy.RECONNECT_MS){
                lastRecoveryReconnect=errorNow;forceScan=true;recoveryEvent("3 BLEDY READ / PONOWNE POLACZENIE");fail("TELEMETRY READ RECOVERY");return;
            }
            context.getSharedPreferences("krupas_diag",0).edit().remove("telemetry_at").remove("media_off_since").apply();
            offSince=-1L;previousTelemetryAt=-1L;
            telemetryTask=this::pollTelemetry;h.postDelayed(telemetryTask,1000);sendNext();return;
        }
        String raw=new String(value,StandardCharsets.US_ASCII).trim();
        java.util.regex.Matcher m=TELEMETRY_FORMAT.matcher(raw);
        String media="U",temp="--";int quality=0;boolean parsed=false;
        if(m.matches()){
            int q=Integer.parseInt(m.group(3));
            String t=m.group(2);
            if((q==0)==t.equals("--")){
                media=m.group(1);temp=t;quality=q;parsed=true;
            }
        }
        long now=SystemClock.elapsedRealtime();
        telemetryFrames++;consecutiveReadErrors=0;
        context.getSharedPreferences("krupas_diag",0).edit().putInt("telemetry_frames",telemetryFrames).putString("telemetry_read_result",parsed?"OK / Q="+quality:"NIEPOPRAWNY FORMAT").apply();
        if("0".equals(media)&&quality==1){
            if(offSince<0L||previousTelemetryAt<0L||now-previousTelemetryAt>3500L)offSince=now;
        }else offSince=-1L;
        previousTelemetryAt=now;
        context.getSharedPreferences("krupas_diag",0).edit()
            .putLong("media_off_since",offSince)
            .putString("telemetry_media",media).putString("telemetry_temp",temp)
            .putInt("telemetry_quality",quality).putString("telemetry_raw",raw)
            .putLong("telemetry_at",now).apply();
        telemetryTask=this::pollTelemetry;
        h.postDelayed(telemetryTask,1000);
        sendNext();
    }
    private void discover(BluetoothGatt source){
        if(servicesRequested||source!=gatt)return;
        servicesRequested=true;
        log("ODKRYWAM USŁUGI (MTU="+negotiatedMtu+")");
        try {if(!source.discoverServices())fail("DISCOVER FALSE");}
        catch(Exception ex){fail("DISCOVER ERROR");}
    }
    void send(String s){
        if(s==null || s.isEmpty())return;
        int separator=s.indexOf(':');
        if(separator>=0 && (s.startsWith("RDS:") || s.startsWith("TITLE:")) &&
                SourceRouter.isPlaceholder(s.substring(separator+1))) {
            context.getSharedPreferences("krupas_diag",0).edit().putString("blocked_tx",s).apply();
            return;
        }
        h.post(()->{
            if(!running)start();
            // Fresh state is resent by MediaBridgeService after reconnect.
            // Old media/stop frames must never outlive the BLE connection.
            if(!ready || write==null)return;
            if ("PHONE:OFF".equals(s)) {
                enqueuePhoneEnd();
                sendNext();
                return;
            }
            if(s.equals(queue.peekLast()))return;
            if(queue.size()>=20){
                // Keep the in-flight frame and a queued call end under backpressure.
                if(busy || "PHONE:OFF".equals(queue.peekFirst()))return;
                queue.clear();
            }
            queue.addLast(s);
            sendNext();
        });
    }
    private void enqueuePhoneEnd() {
        // The outstanding GATT write still owns the first entry until its callback.
        String inFlight = busy ? queue.pollFirst() : null;
        for (Iterator<String> frames = queue.iterator(); frames.hasNext(); ) {
            if (frames.next().startsWith("PHONE:")) frames.remove();
        }
        if (!"PHONE:OFF".equals(inFlight)) queue.addFirst("PHONE:OFF");
        if (inFlight != null) queue.addFirst(inFlight);
        if (queue.size() > 20) queue.removeLast();
    }

    private void sendNext(){
        if(!ready||busy||readingTelemetry||rediscoveringTelemetry||queue.isEmpty()||gatt==null||write==null)return;
        // A due telemetry read can wait one write when the call has just ended.
        if(!"PHONE:OFF".equals(queue.peekFirst()) && telemetry!=null
                && SystemClock.elapsedRealtime()-lastTelemetryPoll>=1000L){
            if(telemetryTask!=null)h.removeCallbacks(telemetryTask);
            pollTelemetry();return;
        }
        try{
            byte[] bytes=limitUtf8(queue.peekFirst(),Math.min(384,Math.max(20,negotiatedMtu-3)));
            busy=true;lastWrite=SystemClock.elapsedRealtime();
            boolean ok;
            if(Build.VERSION.SDK_INT>=33){
                ok=gatt.writeCharacteristic(write,bytes,writeType)==BluetoothGatt.GATT_SUCCESS;
            }else{
                write.setWriteType(writeType);
                write.setValue(bytes);
                ok=gatt.writeCharacteristic(write);
            }
            if(!ok){busy=false;fail("BLE WRITE FALSE");return;}
            String sent = queue.peekFirst();
            String diagnostic = sent.startsWith("PHONE:") && !sent.equals("PHONE:OFF") ? "PHONE" : sent;
            context.getSharedPreferences("krupas_diag",0).edit().putString("last_tx",diagnostic).apply();
            if(writeType==BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE){
                final BluetoothGatt sentOn=gatt;
                h.postDelayed(()->{
                    if(sentOn!=gatt || !ready || !busy)return;
                    if(!queue.isEmpty())queue.pollFirst();
                    busy=false;sendNext();
                },200);
            }
        }catch(Exception ex){busy=false;fail("BLE WRITE "+ex.getClass().getSimpleName());}
    }
    private static byte[] limitUtf8(String text,int limit){
        byte[] raw=text.getBytes(StandardCharsets.UTF_8);
        if(raw.length<=limit)return raw;
        StringBuilder result=new StringBuilder();
        int length=0;
        for(int i=0;i<text.length();){
            int cp=text.codePointAt(i);
            byte[] b=new String(Character.toChars(cp)).getBytes(StandardCharsets.UTF_8);
            if(length+b.length>limit)break;
            result.appendCodePoint(cp);length+=b.length;i+=Character.charCount(cp);
        }
        return result.toString().getBytes(StandardCharsets.UTF_8);
    }
    void watchdog(){
        long now=SystemClock.elapsedRealtime();
        // Validate the actual GATT even if the cached ready flag survived standby.
        if(running && now-lastHealthCheck>=3500L){
            lastHealthCheck=now;
            resume();
            recoverMissingTelemetry(now);
        }
        if(ready&&busy) {
            // Guard only an actual stuck write: timestamps updated on enqueue below.
            if(lastWrite>0 && SystemClock.elapsedRealtime()-lastWrite>7000)fail("TIMEOUT BLE WRITE");
        }
    }
    private long lastWrite;
    private void fail(String reason){
        cancelTasks();log(reason);stopScan();cleanup();
        if(reason.startsWith("SKANOWANIE") || reason.startsWith("SCAN ERROR"))scanFailures++;
        AccessHealth.event(context,"BLE_RETRY "+reason);
        failures++;
        // Reconnect promptly when the ESP comes up after the Android head unit.
        // Bound retries to avoid continuous GATT/scanner churn.
        retry(Math.min(8000,1000*(1<<Math.min(3,failures-1))));
    }
    private void retry(int delay){
        if(!running)return;
        if(retryTask!=null)h.removeCallbacks(retryTask);
        long now=SystemClock.elapsedRealtime();
        long wait=Math.max(delay, Math.max(0L, MIN_ATTEMPT_GAP_MS-(now-lastAttemptAt)));
        retryDueElapsed=now+wait;
        retryTask=()->{retryTask=null;attempt();};
        h.postDelayed(retryTask,wait);
    }
    private void cleanup(){
        ready=false;busy=false;write=null;telemetry=null;readingTelemetry=false;rediscoveringTelemetry=false;
        if(rediscoveryTimeout!=null)h.removeCallbacks(rediscoveryTimeout);
        rediscoveryTimeout=null;consecutiveReadErrors=0;
        if(telemetryTask!=null)h.removeCallbacks(telemetryTask);
        if(telemetryTimeout!=null)h.removeCallbacks(telemetryTimeout);
        telemetryTask=null;telemetryTimeout=null;offSince=-1L;previousTelemetryAt=-1L;
        context.getSharedPreferences("krupas_diag",0).edit()
            .remove("media_off_since").remove("telemetry_at").remove("telemetry_media").remove("telemetry_temp")
            .remove("telemetry_quality").remove("telemetry_raw").putString("telemetry_mode","ROZŁĄCZONO / OCZEKIWANIE").apply();
        queue.clear(); // Discard obsolete titles and CLEAR commands on disconnect.
        BluetoothGatt old=gatt;gatt=null;
        safeClose(old);
    }
    private static void safeClose(BluetoothGatt a){if(a!=null){try{a.disconnect();}catch(Exception ignored){}try{a.close();}catch(Exception ignored){}}}
}

