package pl.krupapiotr.mediaprobe;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;
import java.util.List;

/** Active Android media/RDS -> tagged BLE records for ESP firmware v2.1+. */
public final class MediaBridgeService extends Service {
    static final String ACTION_TEST_FM="pl.krupapiotr.mediaprobe.TEST_FM";
    static final String ACTION_TEST_MP3="pl.krupapiotr.mediaprobe.TEST_MP3";
    static final String ACTION_TEST_MEDIA="pl.krupapiotr.mediaprobe.TEST_MEDIA";
    static final String ACTION_TEST_PHONE="pl.krupapiotr.mediaprobe.TEST_PHONE";
    private static volatile boolean running;
    private static volatile MediaBridgeService active;
    static boolean isRunning() { return running; }
    static boolean requestBleRecovery() {
        MediaBridgeService service=active;
        if(service==null || !running)return false;
        service.h.post(()->{
            if(active!=service || service.ble==null)return;
            service.ble.wake();
            service.h.removeCallbacks(service.loop);
            service.h.post(service.loop);
        });
        return true;
    }
    private final Handler h=new Handler(Looper.getMainLooper());
    private BleDisplayClient ble;
    private final SourceAnnouncement sourceAnnouncement = new SourceAnnouncement();
    private boolean wakeRegistered;
    private final BroadcastReceiver wakeReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            String action = intent.getAction();
            if (Intent.ACTION_SCREEN_OFF.equals(action)) { screenWasOff=true; return; }
            AccessHealth.event(context, "WAKE " + action);
            AccessHealth.recoverNotificationListener(context);
            if(android.bluetooth.BluetoothAdapter.ACTION_STATE_CHANGED.equals(intent.getAction()) &&
                    intent.getIntExtra(android.bluetooth.BluetoothAdapter.EXTRA_STATE,-1)!=android.bluetooth.BluetoothAdapter.STATE_ON)return;
            if ((Intent.ACTION_SCREEN_ON.equals(action) && screenWasOff) ||
                    android.bluetooth.BluetoothAdapter.ACTION_STATE_CHANGED.equals(action))
                beginSync(action);
            if (Intent.ACTION_SCREEN_ON.equals(action)) screenWasOff=false;
            if(ble!=null)ble.wake();
            sentRadio=sentStation=0; // Force current FM text after wake, even if unchanged.
            h.removeCallbacks(loop);
            h.post(loop);
        }
    };
    private PhoneCallMonitor phone;
    private HfpCallMonitor hfp;
    private QfOemBluetoothProbe qfProbe;
    private FmMcuProbe fmMcuProbe;
    static final String ACTION_FM_TRACE_START="pl.krupapiotr.mediaprobe.FM_TRACE_START";
    static final String ACTION_FM_TRACE_STOP="pl.krupapiotr.mediaprobe.FM_TRACE_STOP";
    private CallAudioMonitor callAudio;
    private final CallStatusTracker callTracker = new CallStatusTracker();
    private final CallIdentityCache callIdentity = new CallIdentityCache();
    private boolean phoneDisplayed;
    private long lastQfEnd;
    private String lastCallTrace = "";
    // ESP may still show the previous T| overlay after a BLE/service restart.
    private boolean phoneClearPending = true;
    private String lastPhoneText="";
    private boolean gptDisplayed;
    // ESP may retain a voice overlay when BLE disconnects or the bridge restarts.
    private boolean gptClearPending = true;
    private long lastGptSent;
    private long lastPhoneSent;
    private long testPhoneUntil;
    private boolean registered;
    private String oldMedia="",oldMediaSource="",oldFreq="",oldStation="",oldDab="";
    private long sentMedia, sentRadio, sentStation, sentDab;
    private String oldRadioPackage = "";
    private String oldBrandText = "";
    private long sentBrand;
    private String oldFmStatus = "";
    private boolean radioSessionStopped;
    // Only affects FM text; all other source routing remains unchanged.
    private final StationRdsRotator stationRdsRotator = new StationRdsRotator();
    private long fmInactiveAt;
    private final FmHoldPolicy fmHold = new FmHoldPolicy();
    private final StartupFreshness startup = new StartupFreshness();
    private long lastLoopAt = -1L;
    private boolean screenWasOff;
    private void beginSync(String reason) {
        final long now = SystemClock.elapsedRealtime();
        if (!startup.begin(System.currentTimeMillis(), now)) return;
        // Old UI fields must not become current simply because a later empty
        // accessibility sample renews the old preference timestamp.
        getSharedPreferences("krupas_radio", 0).edit().clear().apply();
        getSharedPreferences("krupas_fm_diagnostics", 0).edit()
                .remove("status_seen").remove("status_audio").apply();
        fmHold.reset();
        stationRdsRotator.reset();
        fmInactiveAt = startup.sinceWall();
        oldFreq=oldStation=oldRadioPackage=oldFmStatus="";
        oldMedia=oldMediaSource=oldDab="";
        sentMedia=sentRadio=sentStation=sentDab=0;
        sourceAnnouncement.reset();
        diag("startup_sync", "NOWA SESJA / " + reason + " / oczekiwanie na aktualne dane");
        AccessHealth.event(this, "FRESH_SYNC " + reason);
        if (fmMcuProbe != null) fmMcuProbe.start();
    }
    private final Runnable loop=new Runnable(){@Override public void run(){
        long now = SystemClock.elapsedRealtime();
        if (lastLoopAt >= 0 && now - lastLoopAt > 12000L) beginSync("LOOP_GAP");
        lastLoopAt = now;
        try{refresh();}catch(Exception e){diag("error",e.toString());}
        h.postDelayed(this,1500);
    }};

    @Override public void onCreate(){
        super.onCreate();
        foreground();
        beginSync("SERVICE_CREATE");
        running=true;
        active=this;
        RecoveryScheduler.ensure(this);
        ble=new BleDisplayClient(this,()->{
            oldMedia="";oldMediaSource="";oldFreq="";oldStation="";oldDab="";sentMedia=sentRadio=sentStation=sentDab=0;
            sourceAnnouncement.reset();
            phoneDisplayed=false;lastPhoneSent=0;lastPhoneText="";
            gptDisplayed=false;lastGptSent=0;
            gptClearPending=true;
            oldBrandText="";sentBrand=0;
            oldFmStatus="";
            phoneClearPending=true;
            diag("connect",""+System.currentTimeMillis());
            AccessHealth.recoverNotificationListener(this);
            if (fmMcuProbe != null) fmMcuProbe.start();
            h.removeCallbacks(loop);
            h.post(loop);
        });
        ble.start();
        phone=new PhoneCallMonitor(this);
        phone.start();
        hfp=new HfpCallMonitor(this);
        hfp.start();
        qfProbe=new QfOemBluetoothProbe(this);
        qfProbe.start();
        fmMcuProbe=new FmMcuProbe(this);
        fmMcuProbe.start();
        callAudio=new CallAudioMonitor(this);
        registerMusicReceiver();
        IntentFilter wake = new IntentFilter();
        wake.addAction(Intent.ACTION_SCREEN_ON);
        wake.addAction(Intent.ACTION_SCREEN_OFF);
        wake.addAction(Intent.ACTION_USER_PRESENT);
        wake.addAction(android.bluetooth.BluetoothAdapter.ACTION_STATE_CHANGED);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(wakeReceiver, wake, Context.RECEIVER_EXPORTED);
        else registerReceiver(wakeReceiver, wake);
        wakeRegistered = true;
        AccessHealth.event(this, "BRIDGE_CREATED");
        h.post(loop);
    }
    @Override public int onStartCommand(Intent intent,int flags,int startId){
        if(ble!=null)ble.resume();
        RecoveryScheduler.ensure(this);
        String trigger=intent==null?"SYSTEM_STICKY":intent.getStringExtra("bridge_trigger");
        if(trigger==null)trigger="MANUAL_OR_ACTIVITY";
        BootReceiver.record(this,"BRIDGE_RUNNING "+trigger);
        if(intent!=null && ACTION_FM_TRACE_START.equals(intent.getAction())) {
            FmTrace.begin(this);
            fmMcuProbe.start();
        }
        if(intent!=null && ACTION_FM_TRACE_STOP.equals(intent.getAction())) {
            FmTrace.end(this); // Keep the normal receive-only MCU listener alive.
        }
        if(intent!=null && ACTION_TEST_FM.equals(intent.getAction())){
            ble.send("FM:107.0"); ble.send("RDS:TEST FM");
        }
        if(intent!=null && ACTION_TEST_MP3.equals(intent.getAction())) ble.send("TITLE:KRUPAS TEST MP3");
        if(intent!=null && ACTION_TEST_MEDIA.equals(intent.getAction())) {
            if(ble.ready()) { ble.send("TEST:MEDIA691"); diag("media_test","TEST MEDIA - TX"); }
            else diag("media_test","BRAK BLE - TEST NIE WYSLANY");
        }
        if(intent!=null && ACTION_TEST_PHONE.equals(intent.getAction())) {
            testPhoneUntil=System.currentTimeMillis()+6000;
            phoneDisplayed=false; // force test message even after an earlier test
            diag("phone_test","TEST 6 SEKUND; PHONE:OFF konczy test");
        }
        if(hfp!=null)hfp.start(); // retry HFP registration after BLE permission granted
        h.removeCallbacks(loop);
        h.post(loop);
        return START_STICKY;
    }
    @Override public void onDestroy(){
        running=false;
        if(active==this)active=null;
        h.removeCallbacks(loop);
        if(registered)unregisterReceiver(musicReceiver);
        if(wakeRegistered)unregisterReceiver(wakeReceiver);
        if(phone!=null)phone.stop();
        if(hfp!=null)hfp.stop();
        if(qfProbe!=null)qfProbe.stop();
        if(fmMcuProbe!=null)fmMcuProbe.stop();
        FmTrace.end(this);
        if(ble!=null)ble.stop();
        super.onDestroy();
    }
    @Override public IBinder onBind(Intent intent){return null;}
    private void foreground(){
        NotificationManager mgr=(NotificationManager)getSystemService(NOTIFICATION_SERVICE);
        String id="krupas_media_bridge";
        if(Build.VERSION.SDK_INT>=26){
            NotificationChannel channel=new NotificationChannel(id,"KRUPAS Media",NotificationManager.IMPORTANCE_LOW);
            channel.setDescription("Połączenie z wyświetlaczem ZAFIRA-DISPLAY");
            mgr.createNotificationChannel(channel);
        }
        Intent open=new Intent(this,MainActivity.class);
        int flags=PendingIntent.FLAG_UPDATE_CURRENT;
        if(Build.VERSION.SDK_INT>=23)flags|=PendingIntent.FLAG_IMMUTABLE;
        PendingIntent tap=PendingIntent.getActivity(this,0,open,flags);
        Notification.Builder builder=Build.VERSION.SDK_INT>=26 ? new Notification.Builder(this,id):new Notification.Builder(this);
        Notification n=builder.setContentTitle("KRUPAS Media — BLE")
                .setContentText("Nasłuch FM, MP3 i DAB-Z")
                .setSmallIcon(android.R.drawable.ic_media_play)
                .setOngoing(true).setContentIntent(tap).build();
        startForeground(19,n);
    }
    private void traceCall(String state) {
        if(state.equals(lastCallTrace)) return;
        lastCallTrace=state;
        SharedPreferences p=getSharedPreferences("krupas_diag",0);
        String[] lines=(p.getString("call_trace","")+System.currentTimeMillis()+" "+state+"\n").split("\\n");
        StringBuilder log=new StringBuilder();
        for(int i=Math.max(0,lines.length-40);i<lines.length;i++) log.append(lines[i]).append("\n");
        p.edit().putString("call_trace",log.toString()).apply();
    }
    private void diag(String k,String v){getSharedPreferences("krupas_diag",0).edit().putString(k,v).apply();}
    private static String elapsedReadable(long millis) {
        long seconds = Math.max(0L, millis) / 1000L;
        return seconds < 60L ? seconds + " s" :
                (seconds / 60L) + " min " + (seconds % 60L) + " s";
    }
    private void refresh(){
        if (ble == null) return;
        ble.watchdog();
        RecoveryScheduler.ensure(this);
        AccessHealth.summary(this);
        AccessHealth.recoverNotificationListener(this);
        if(qfProbe!=null)qfProbe.sample();
        final long now = System.currentTimeMillis();
        final SharedPreferences radio = getSharedPreferences("krupas_radio", 0);
        final String radioPackage = radio.getString("pkg", "");
        final boolean oemFm = SourceRouter.isRadioPackage(radioPackage) && !SourceRouter.isNavRadioPackage(radioPackage);
        final long radioSeen = radio.getLong("seen", 0);
        final boolean currentUi = startup.accepts(radioSeen, now);
        final String freq = currentUi ? SourceRouter.clean(radio.getString("freq", "")) : "";
        String station = currentUi ? SourceRouter.cleanRds(radio.getString("station", "")) : "";
        final String screenRds = currentUi ? SourceRouter.cleanRds(radio.getString("rds", "")) : "";
        final long rdsSeen = radio.getLong("rds_seen", 0);
        final boolean radioVisible = currentUi && radio.getBoolean("visible", false);
        // The accessibility window may be hidden while the radio keeps playing.
        // Accept only recent captured metadata; never treat cached text as indefinitely live.
        boolean radioLive = currentUi &&
                now >= radioSeen && now - radioSeen <= 25000 &&
                (!freq.isEmpty() || !station.isEmpty() || !screenRds.isEmpty());

        MediaResult media = findPlayingMedia();
        // DAB-Z notifications do not always expose a MediaSession.
        if (media.title.isEmpty() && !media.dab) {
            MediaResult dabNotification = MediaProbeNotificationService.activeDab(this);
            if (dabNotification.dab) media = dabNotification;
        }
        if (media.title.isEmpty() && !radioSessionStopped && !media.dab) {
            MediaResult notification = MediaProbeNotificationService.activeRadio(this);
            if (notification.radio && (!media.radio || notification.pkg.equals(media.pkg))) media = notification;
        }
        if (media.title.isEmpty() && !media.radio && !media.dab) media = fallbackDabUi(now);
        // A fresh, visible LOCAL MP3 title wins over delayed legacy broadcasts.
        // YouTube, MP4, DAB+ and FM retain the exact previous routing.
        MediaResult localMp3 = fallbackVisibleMp3(now, radioSeen);
        if (media.title.isEmpty() && !media.radio && !media.dab &&
                SourceRouter.isLocalMp3Package(localMp3.pkg) && !localMp3.title.isEmpty())
            media = localMp3;
        if (media.title.isEmpty() && !media.radio && !media.dab) media = fallbackLegacy(now);
        if (media.title.isEmpty() && !media.radio && !media.dab) media = localMp3;
        if (media.title.isEmpty() && !media.radio && !media.dab) media = fallbackNotification(now, radioSeen);
        if (radioSessionStopped && !media.radio) radioLive = false;
        if (media.radio) {
            radioLive = true;
            // Prefer actual radio session/notification data. Do not reuse UI
            // metadata indefinitely or associate another radio's screen with it.
            // An active controller snapshot is preferable to retained UI.
            // Keep a genuinely current, visible same-package label for rotation.
            station = StartupFreshness.radioLabel(media.pkg, radioPackage,
                    radioVisible, station, SourceRouter.cleanRds(media.title));
        }

        // Keep recently confirmed FM through missing UI samples, but yield to a
        // positive stop or a different media source. A retained fallback covers
        // NavRadio builds without background session/notification evidence.
        final boolean otherSource = !media.radio && (media.dab || !media.title.isEmpty());
        final boolean stopped = radioSessionStopped && !media.radio;
        final long uptime = SystemClock.elapsedRealtime();
        final boolean fmRetained = fmHold.update(uptime, radioLive, stopped, otherSource);
        if (fmRetained && !radioLive) radioLive = true;
        diag("fm_hold", stopped ? "STOP SESJI" : otherSource ? "INNE ZRODLO" :
                fmRetained ? "PODTRZYMANIE / brak nowych danych UI" :
                radioLive ? "AKTYWNE FM" : "BRAK POTWIERDZENIA FM");

        // Prefer fresh RDS from the same radio over the fixed station label.
        boolean rdsCurrent = radioLive && startup.accepts(rdsSeen, now) &&
                now - rdsSeen <= FmHoldPolicy.GRACE_MS && !screenRds.isEmpty() &&
                !SourceRouter.sameRadioLabel(screenRds, station) &&
                (!media.radio || media.pkg.equals(radio.getString("pkg", "")));
        diag("rds_status", "station=" + station + " / rds=" + screenRds +
                " / active=" + rdsCurrent + " / age=" + (rdsSeen == 0 ? -1 : now - rdsSeen));
        diag("media_status", media.pkg + " / " + media.title + " / " + media.state);
        diag("radio_status", radio.getString("pkg", "") + " / " + freq +
                " / " + station + " / age=" + (radioSeen == 0 ? -1 : now - radioSeen) +
                "ms / visible=" + radioVisible);

        // An actually PLAYING media session is more reliable than a remembered
        // FM label. Visible live radio wins over legacy/notification fallbacks.
        boolean playingSession = "PLAYING".equals(media.state) && !media.radio;
        boolean preferDab = MediaRoutePolicy.preferDab(media.dab, !media.title.isEmpty(),
                media.state, radioLive, radioVisible);
        boolean preferRadio = !preferDab && radioLive && !playingSession;
        // When NavRadio+ provides a custom station label and live RDS, show
        // RDS for ten seconds, then the label for ten seconds.
        // Keep the existing BLE RDS: protocol and the unchanged FM frequency line.
        String radioText;
        if (preferRadio && oemFm) {
            stationRdsRotator.reset();
            radioText = station;
        } else if (preferRadio) {
            if (rdsSeen <= fmInactiveAt || now < rdsSeen || now - rdsSeen > FmHoldPolicy.GRACE_MS)
                stationRdsRotator.expireRds();
            radioText = stationRdsRotator.select(now, radio.getString("pkg", "") + "|" + freq, station,
                    rdsCurrent && rdsSeen > fmInactiveAt ? screenRds : "");
        } else {
            stationRdsRotator.reset();
            fmInactiveAt = now;
            radioText = rdsCurrent ? screenRds : station;
        }
        diag("startup_sync", startup.status(now, preferRadio ? "FM" :
                preferDab ? "DAB" : !media.title.isEmpty() ? "MEDIA" : "NONE",
                preferRadio ? radioText : media.title, media.state, currentUi, ble.ready()));
        diag("dab_status", (preferDab ? "AKTYWNE" : "NIEAKTYWNE") + " / " +
                media.pkg + " / " + (media.dab ? media.title : "") + " / " + media.state);
        diag("route", preferDab ? "DAB+ / " + media.state :
                preferRadio ? "RADIO / " + media.state :
                !media.title.isEmpty() ? (SourceRouter.isYouTubePackage(media.pkg) ? "YOUTUBE" : "MP3 / MEDIA") : "BRAK AKTYWNEGO ZRODLA");

        // Missing OEM Bluetooth window is not evidence of a hangup.
        boolean hfpActive = hfp != null && hfp.active();
        boolean localCall = phone != null && phone.isActive();
        SharedPreferences phoneUi = getSharedPreferences("krupas_phone_ui",0);
        long positiveSeen = phoneUi.getLong("active_positive_seen",0);
        // The OEM popup may be visible only for one scan. Do not invalidate
        // independent positive UI evidence just because the next scan cannot
        // see the window; an explicit end still takes precedence.
        long uiEndedSeen=phoneUi.getLong("ended_seen",0);
        boolean uiCall = PhoneUiDetector.freshPositive(now,positiveSeen,uiEndedSeen);
        long windowSeen = phoneUi.getLong("window_seen",0);
        boolean phoneWindow = phoneUi.getBoolean("phone_window",false) &&
                windowSeen>0 && now>=windowSeen && now-windowSeen<=7000;
        long hintSeen = phoneUi.getLong("caller_positive_seen",0);
        boolean callerEvidence = hintSeen>0 && now>=hintSeen && now-hintSeen<=4000;
        CallAudioMonitor.Snapshot audio = callAudio==null?null:callAudio.snapshot();
        boolean audioCandidate = audio!=null && CallAudioRules.likelyCall(
                audio.mode,audio.sco,audio.voicePlayback,phoneWindow);
        MediaProbeNotificationService.CallSnapshot notificationCall =
                MediaProbeNotificationService.activeCall(this);
        // Phone and GPT evidence are independent of FM/UI metadata freshness.
        // A real HFP/phone call takes precedence over a lingering GPT notification.
        boolean gptVoice = MediaProbeNotificationService.activeGptVoice();
        boolean audioInCall = audio != null &&
                audio.mode == android.media.AudioManager.MODE_IN_CALL;
        boolean callConfirmed = VoiceOverlayPolicy.phoneEvidence(localCall, uiCall,
                hfpActive, notificationCall.active, audioCandidate && phoneWindow, gptVoice, audioInCall);
        diag("gpt_voice",gptVoice?"WYKRYTO ROZMOWE CHATGPT":"NIEAKTYWNE");
        if (ble.ready()) {
            String brandText = getSharedPreferences("krupas_brand",MODE_PRIVATE).getString("text","TELE TECHNIKA").trim();
            if (brandText.isEmpty()) brandText="TELE TECHNIKA";
            if (!brandText.equals(oldBrandText) || now-sentBrand>=10000L) {
                ble.send("BRAND:"+brandText);
                oldBrandText=brandText;sentBrand=now;
                diag("brand_text","TX BRAND: "+brandText+" / wymaga obslugi BRAND w ESP");
            }
        }
        // A number in a BT window is identity evidence, not a call by itself.
        diag("call_notification",notificationCall.active?
                "AKTYWNE / pkg="+notificationCall.pkg+" / numer="+notificationCall.hasNumber:
                "BRAK");
        // End signals are explicit: HFP TERMINATED, telephony IDLE transition or UI ended.
        // A generic OEM screen can show an end label while a real call is still active.
        // Do not let weak UI end evidence override a current strong call signal.
        long uiEndAt = VoiceOverlayPolicy.uiEndEvidence(phoneUi.getLong("ended_seen",0),
                hfpActive, localCall, audioInCall);
        long hfpEndAt = hfpActive || localCall ? 0L : (hfp==null?0:hfp.endedAt());
        long localEndAt = localCall || hfpActive ? 0L : (phone==null?0:phone.endedAt());
        long endAt = Math.max(uiEndAt, Math.max(hfpEndAt, localEndAt));
        boolean holdSample = audioCandidate && (audio.sco || audio.voicePlayback);
        QfCallSignal qf=QfCallSignal.INSTANCE;
        if(endAt>lastQfEnd && endAt<=now){
            lastQfEnd=endAt;
            qf.clear();
            CallWindowLease.INSTANCE.clear();
        }
        String qfSource=qf.evidence(uptime,gptVoice);
        boolean qfHold=qf.hold(uptime,phoneDisplayed && testPhoneUntil==0,gptVoice);
        diag("qf_call",qf.status(uptime)+" / podtrzymanie="+qfHold);
        callConfirmed |= !qfSource.isEmpty();
        boolean sameWindow=CallWindowLease.INSTANCE.fresh(uptime);
        boolean ongoingCall = callTracker.update(now,callConfirmed,endAt,holdSample,gptVoice,qfHold,sameWindow);
        if(!ongoingCall && phoneDisplayed) {
            qf.clear();
            CallWindowLease.INSTANCE.clear();
        }
        diag("call_window_lease",sameWindow?"TO SAMO OKNO / SWIEZE":"BRAK SWIEZEGO OKNA");
        boolean audioHold = ongoingCall && !callConfirmed && holdSample;
        String evidence = hfpActive ? "HFP" : localCall ? "TELEFONIA" :
                uiCall ? "OKNO ROZMOWY" : !qfSource.isEmpty()?qfSource : qfHold?"QF PODTRZYMANIE":audioCandidate ? "AUDIO BT" :
                notificationCall.active ? "POWIADOMIENIE ROZMOWY" : audioHold ? "AUDIO PODTRZYMANIE" : "BRAK";
        diag("audio_status",(audio==null?"NIEDOSTEPNE":audio.status())+
                " / oknoBT="+phoneWindow+" / probka="+audioCandidate+
                " / rozmowa="+ongoingCall);
        diag("call_decision","ROZMOWA="+ongoingCall+
                " / zrodlo="+evidence+" / oknoBT="+phoneWindow+
                " / BLE="+ble.ready()+
                " / "+callTracker.reason()+
                (ongoingCall ? " / ostatnie potwierdzenie "+
                    elapsedReadable(now-callTracker.lastEvidenceAt())+" temu":""));
        // This call alone owns its cached identity. An actual end (including
        // the tracker grace timeout) clears it before another call may start.
        traceCall("HFP="+hfpActive+" TEL="+localCall+" UI="+uiCall+" WINDOW="+phoneWindow+
                " AUDIO="+audioCandidate+" NOTIF="+notificationCall.active+" BLE="+ble.ready()+
                " QF="+qfSource+" QF_HOLD="+qfHold+" AUDIO_HOLD="+audioHold+" END="+endAt+" STATE="+ongoingCall+" "+callTracker.reason()+
                " "+(audio==null?"NO_AUDIO":audio.status()));
        if(!ongoingCall) callIdentity.clear();
        if(ongoingCall)testPhoneUntil=0;
        boolean testCall=!ongoingCall && now<testPhoneUntil;
        // Phone overlays are emitted only on confirmed call evidence. ESP
        // renders the existing T| marker from a PHONE: payload.
        if(ongoingCall||testCall){
            // Exit GPT before sending PHONE; never send SOURCE:OFF during an overlay.
            if(gptDisplayed || gptClearPending){
                gptClearPending=true;
                if(ble.ready()){
                    ble.send("GPT:OFF");
                    gptClearPending=false;
                }
            }
            gptDisplayed=false;lastGptSent=0;
            String phase=CallDisplayPolicy.select(
                    hfpActive, hfpActive?hfp.phase():"",
                    uiCall, uiCall?phoneUi.getString("positive_phase",""):"",
                    phone!=null&&phone.isRinging(),
                    notificationCall.active,notificationCall.phase);
            String number=PhoneUiDetector.firstNumber(
                    hfpActive?hfp.display():"",
                    uiCall?phoneUi.getString("display",""):"",
                    callerEvidence && phoneWindow?phoneUi.getString("caller_hint",""):"",
                    notificationCall.active?notificationCall.display:"");
            // Never show a number during ringing/dialing, and never reuse
            // a number from an earlier call as the new caller's identity.
            // A fresh name from the confirmed OEM call window or active call
            // notification takes precedence over the number. No contacts
            // permission or phonebook syncing is required for this path.
            long callerNameSeen=phoneUi.getLong("caller_name_seen",0);
            boolean freshUiName=uiCall && callerNameSeen>0 && now>=callerNameSeen &&
                    now-callerNameSeen<=6000;
            String callerName=PhoneUiDetector.firstName(
                    freshUiName?phoneUi.getString("caller_name",""):"",
                    notificationCall.active?notificationCall.callerName:"");
            // Identity is latched for THIS confirmed call, not just 4/6 seconds.
            // A momentarily hidden OEM phone window must not erase the label.
            // The cache never keeps caller data after the call ends.
            CallIdentityCache.Snapshot identity = ongoingCall
                    ? callIdentity.update(number, callerName)
                    : CallIdentityCache.Snapshot.EMPTY;
            String display=CallDisplayPolicy.display(phase,identity.number,identity.name,testCall);
            diag("call_phase",(testCall?"TEST":phase)+
                    " / numer_dostepny="+(!identity.number.isEmpty())+
                    " / nazwa_dostepna="+(!identity.name.isEmpty())+
                    " / numer_utrzymany="+(identity.numberCached)+
                    " / nazwa_utrzymana="+(identity.nameCached));
            diag("route",testCall?"TELEFON / TEST":
                    "TELEFON / "+(callConfirmed?evidence:"PODTRZYMANIE"));
            if(ble.ready()&&(!phoneDisplayed||!display.equals(lastPhoneText)||
                    now-lastPhoneSent>=2000)){
                ble.send("PHONE:"+display);
                diag("phone_tx","PHONE / wyslano do kolejki");
                traceCall("TX PHONE / "+callTracker.reason());
                lastPhoneText=display;
                phoneDisplayed=true;
                phoneClearPending=false;
                lastPhoneSent=now;
            }
            return;
        }
        if(phoneDisplayed || phoneClearPending){
            // PHONE:OFF must also be sent once on each BLE reconnect. Otherwise
            // an ESP retaining callActive=true ignores FM/MP3 test/source data.
            if(ble.ready()){
                traceCall("TX PHONE:OFF / "+callTracker.reason());
                ble.send("PHONE:OFF");
                phoneClearPending=false;
            }
            phoneDisplayed=false;
            lastPhoneSent=0;
            lastPhoneText="";
            sourceAnnouncement.reset();
            oldMedia=oldMediaSource=oldFreq=oldStation=oldDab="";
            sentMedia=sentRadio=sentStation=sentDab=0;
        }

        // Restore the established GPT protocol rather than clearing the display.
        // PHONE:OFF above runs before GPT:ON when a phone call has just ended.
        if(gptVoice){
            if(ble.ready() && (!gptDisplayed || now-lastGptSent>=5000L)){
                ble.send("GPT:ON");
                gptDisplayed=true;lastGptSent=now;
                gptClearPending=false;
            }
            diag("route","GPT VOICE / TX GPT:ON");
            return;
        }
        if(gptDisplayed || gptClearPending){
            gptClearPending=true;
            if(ble.ready()){
                ble.send("GPT:OFF");
                gptClearPending=false;
            }
            gptDisplayed=false;lastGptSent=0;
            sourceAnnouncement.reset();
            oldMedia=oldMediaSource=oldFreq=oldStation=oldDab="";
            sentMedia=sentRadio=sentStation=sentDab=0;
            oldFmStatus="";
        }

        // Do not update cached sent values while BLE is disconnected.
        // After reconnection the ready callback resets all caches.
        if (!ble.ready()) return;

        // Native DAB protocol is now permanent; no test-mode preference.
        if (!preferDab && !oldDab.isEmpty()) {
            ble.send("DAB:STOP");
            ble.send("MEDIA:STOP");
            oldDab=""; sentDab=0;
            oldMedia=""; oldMediaSource=""; sentMedia=0;
        }
        String outgoingSource = preferDab ? "DAB" :
                preferRadio ? "FM" : !media.title.isEmpty() ?
                (SourceRouter.isYouTubePackage(media.pkg) ? "YT" : "MP3") : "OFF";
        java.util.List<String> sourceCommands = sourceAnnouncement.commands(
                outgoingSource, SystemClock.elapsedRealtime());
        for (String command : sourceCommands) ble.send(command);
        // CLEAR:ALL invalidates ESP caches, so resend all active metadata too.
        if (sourceCommands.contains("CLEAR:ALL")) {
            oldMedia=oldMediaSource=oldFreq=oldStation=oldDab="";
            sentMedia=sentRadio=sentStation=sentDab=0;
            oldFmStatus="";
        }
        if (preferDab) {
            if (!oldFreq.isEmpty() || !oldStation.isEmpty() || !oldFmStatus.isEmpty()) {
                ble.send("CLEAR:FM");
                oldFmStatus = "";
                ble.send("CLEAR:RDS");
                oldFreq=oldStation=""; sentRadio=sentStation=0;
            }
            if (!media.title.equals(oldDab) || now-sentDab >= 10000) {
                ble.send("DAB:TEXT:" + media.title);
                oldDab=media.title; oldMedia=media.title; oldMediaSource="DAB"; sentDab=sentMedia=now;
            }
        }
        else if (preferRadio) {
            if (!oldMedia.isEmpty()) {
                ble.send("MEDIA:STOP");
                oldMedia = "";
                oldMediaSource = "";
                sentMedia = 0;
            }

            final boolean frequencyChanged = !freq.equals(oldFreq) || !radioPackage.equals(oldRadioPackage);
            oldRadioPackage = radioPackage;
            final boolean stationChanged = !radioText.equals(oldStation);

            if (frequencyChanged || sentRadio == 0) {
                // Clear FM suffix before invalidating RDS, so a flag cannot
                // become the first-line fallback during a retune.
                ble.send("CLEAR:FM");
                oldFmStatus = "";
            }
            if (frequencyChanged && (!oldFreq.isEmpty() || (oemFm && !oldStation.isEmpty()))) {
                ble.send("CLEAR:RDS");
                oldStation = "";
            }
            oldFreq = freq;
            sentRadio = now;

            if (!radioText.isEmpty() && (frequencyChanged || stationChanged || now - sentStation >= 10000)) {
                ble.send("RDS:" + radioText);
                oldStation = radioText;
                sentStation = now;
            } else if (!oemFm && radioText.isEmpty() && !oldStation.isEmpty() && !frequencyChanged) {
                // An empty observation is not a station stop. Keep the last
                // valid text until a retune, source switch or positive stop.
                if (now - sentStation >= 10000) {
                    ble.send("RDS:" + oldStation);
                    sentStation = now;
                }
            }
            // ESP 1.9x41 appends the FM: value to RADIO FM in the third line.
            // Never send a suffix without a station already sent: the same
            // value is also the firmware's first-line fallback when RDS is empty.
            String status = fmMcuProbe == null ? "" : fmMcuProbe.state().suffix(freq);
            if(fmMcuProbe!=null) diag("fm_mcu_state",fmMcuProbe.state().summary(freq));
            SharedPreferences fmUi=getSharedPreferences("krupas_fm_diagnostics",0);
            String navAudio=FmIndicatorPolicy.currentNavAudio(now,fmUi.getLong("status_seen",0),radioVisible,
                radioPackage,freq,fmUi.getString("status_pkg",""),fmUi.getString("status_freq",""),fmUi.getString("status_audio",""));
            if(fmUi.getLong("status_seen",0)<=fmInactiveAt) navAudio="";
            diag("fm_nav_audio",SourceRouter.isNavRadioPackage(radioPackage) ? (navAudio.isEmpty()?"NIEROZSTRZYGNIETE":navAudio+(radioVisible?"":" / OSTATNI ODCZYT")) : "NIE NAVRADIO");
            status=FmIndicatorPolicy.appendAudio(status,navAudio,ble.fmPayloadBudget());
            if (radioText.isEmpty() || oldStation.isEmpty() ||
                    (media.radio && !media.pkg.equals(radioPackage))) status = "";
            if (!status.equals(oldFmStatus)) {
                ble.send(status.isEmpty() ? "CLEAR:FM" : "FM:" + status);
                oldFmStatus = status;
            }
            diag("fm_line3", status.isEmpty() ? "RADIO FM" : "RADIO FM " + status);
        }
        else if (!media.title.isEmpty()) {
            if (!oldFreq.isEmpty() || !oldStation.isEmpty() || !oldFmStatus.isEmpty()) {
                ble.send("CLEAR:FM");
                oldFmStatus = "";
                ble.send("CLEAR:RDS");
                oldFreq = "";
                oldStation = "";
                sentRadio = sentStation = 0;
            }
            // ESP understands YT:, while plain TITLE: may keep the old R| tag.
            final String nextSource = SourceRouter.isYouTubePackage(media.pkg) ? "YT" : "MP3";
            if (!media.title.equals(oldMedia) || !nextSource.equals(oldMediaSource) || now - sentMedia >= 10000) {
                ble.send(("YT".equals(nextSource) ? "YT:" : "TITLE:") + media.title);
                oldMedia = media.title;
                oldMediaSource = nextSource;
                sentMedia = now;
            }
        }
        else {
            // Stop once there is no live source and FM has been explicitly released.
            if (!oldMedia.isEmpty()) {
                ble.send("MEDIA:STOP");
                oldMedia = "";
                oldMediaSource = "";
                sentMedia = 0;
            }
            if (!oldFreq.isEmpty() || !oldStation.isEmpty() || !oldFmStatus.isEmpty()) {
                ble.send("CLEAR:FM");
                oldFmStatus = "";
                ble.send("CLEAR:RDS");
                oldFreq = oldStation = "";
                sentRadio = sentStation = 0;
            }
        }
    }
    private MediaResult findPlayingMedia(){
        MediaResult best=new MediaResult();
        radioSessionStopped = false;
        StringBuilder sessionLog = new StringBuilder();
        try{
            MediaSessionManager manager=(MediaSessionManager)getSystemService(MEDIA_SESSION_SERVICE);
            ComponentName listener=new ComponentName(this,MediaProbeNotificationService.class);
            List<MediaController> sessions=manager.getActiveSessions(listener);
            if(sessions==null) {
                diag("session_error","BRAK LISTY SESJI");
                return best;
            }
            // The previous failure must not remain visible after successful access.
            diag("session_error","OK");
            for(MediaController c:sessions){
                PlaybackState state=c.getPlaybackState();
                String pkg=c.getPackageName();
                boolean isRadio = SourceRouter.isRadioPackage(pkg);
                boolean isDab = SourceRouter.isDabPackage(pkg);
                sessionLog.append(pkg).append(" state=").append(state==null ? -1 : state.getState()).append("; ");
                if(state==null||state.getState()!=PlaybackState.STATE_PLAYING) {
                    if (isRadio && state!=null && (state.getState()==PlaybackState.STATE_PAUSED ||
                            state.getState()==PlaybackState.STATE_STOPPED || state.getState()==PlaybackState.STATE_NONE)) radioSessionStopped=true;
                    continue;
                }
                MediaMetadata m=c.getMetadata();
                if (isDab) {
                    MediaResult candidate=new MediaResult();
                    candidate.pkg=pkg;candidate.dab=true;candidate.state="PLAYING";
                    candidate.title=m==null ? "" : SourceRouter.dabDisplay(
                        str(m.getText(MediaMetadata.METADATA_KEY_TITLE)),
                        str(m.getText(MediaMetadata.METADATA_KEY_ARTIST)),
                        str(m.getText(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)),
                        str(m.getText(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE)));
                    if (!candidate.title.isEmpty()) best=candidate;
                    continue;
                }
                if (isRadio) {
                    MediaResult candidate=new MediaResult();
                    candidate.pkg=pkg;candidate.radio=true;candidate.state="RADIO SESSION";
                    candidate.title=m==null ? "" : SourceRouter.radioDisplay(
                        str(m.getText(MediaMetadata.METADATA_KEY_TITLE)), str(m.getText(MediaMetadata.METADATA_KEY_ARTIST)),
                        str(m.getText(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)), str(m.getText(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE)));
                    if (best.state.equals("NONE") || best.radio) best=candidate;
                    continue;
                }
                String title=m==null?"":SourceRouter.mediaDisplay(str(m.getText(MediaMetadata.METADATA_KEY_TITLE)),str(m.getText(MediaMetadata.METADATA_KEY_ARTIST)));
                if(title.isEmpty()&&m!=null)title=SourceRouter.clean(str(m.getText(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)));
                if(title.isEmpty())continue;
                MediaResult candidate=new MediaResult();candidate.pkg=pkg;candidate.title=title;candidate.state="PLAYING";
                if(best.title.isEmpty() || best.radio || (SourceRouter.isAudioPackage(pkg)&&!SourceRouter.isAudioPackage(best.pkg)))best=candidate;
            }
        }catch(SecurityException err){diag("session_error","WŁĄCZ DOSTĘP DO POWIADOMIEŃ: "+err.getMessage());}
        catch(Exception err){diag("session_error",err.toString());}
        diag("sessions", sessionLog.toString());
        if(best.radio) radioSessionStopped=false;
        return best;
    }
    private static String str(CharSequence a){return a==null?"":a.toString();}
    private MediaResult fallbackDabUi(long now) {
        MediaResult m = new MediaResult();
        SharedPreferences p=getSharedPreferences("krupas_dab_ui",0);
        long stamp=p.getLong("seen",0);
        if(!startup.accepts(stamp, now) || now-stamp>7000 || !p.getBoolean("visible",false))return m;
        m.title=SourceRouter.clean(p.getString("title",""));
        if(m.title.isEmpty())return m;
        m.pkg=p.getString("pkg","com.zoulou.dab");m.state="DAB UI";m.dab=true;
        return m;
    }
    private MediaResult fallbackLegacy(long now){
        SharedPreferences p=getSharedPreferences("krupas_legacy",0);
        MediaResult x=new MediaResult();
        long t=p.getLong("seen",0);
        if(!startup.accepts(t, now) || now-t>8000 || !p.getBoolean("playing",false))return x;
        x.title=SourceRouter.mediaDisplay(p.getString("title",""),p.getString("artist",""));
        x.pkg=p.getString("pkg","legacy");x.state="LEGACY";
        return x;
    }
    private MediaResult fallbackVisibleMp3(long now,long radioSeen){
        MediaResult m=new MediaResult();
        SharedPreferences p=getSharedPreferences("krupas_mp3_ui",0);
        long stamp=p.getLong("seen",0);
        if(!startup.accepts(stamp, now) || now-stamp>7000 || stamp<radioSeen || !p.getBoolean("visible",false))return m;
        m.title=SourceRouter.clean(p.getString("title",""));
        m.pkg=p.getString("pkg","mp3-ui");m.state="MP3 UI";
        return m;
    }
    private MediaResult fallbackNotification(long now,long radioSeen){
        MediaResult m=new MediaResult();
        SharedPreferences p=getSharedPreferences("krupas_mp3_notification",0);
        long t=p.getLong("seen",0);
        if(!startup.accepts(t, now) || now-t>12000 || t<radioSeen)return m;
        m.title=SourceRouter.clean(p.getString("title",""));
        m.pkg=p.getString("pkg","notification");m.state="NOTIFICATION";
        return m;
    }
    static class MediaResult {String title="",pkg="",state="NONE";boolean radio,dab;}
    private final BroadcastReceiver musicReceiver=new BroadcastReceiver(){
        @Override public void onReceive(Context c,Intent i){
            if(i==null)return;
            // Queue updates describe upcoming items, not current playback.
            if ("com.android.music.queuechanged".equals(i.getAction())) return;
            if ("com.android.music.playbackcomplete".equals(i.getAction())) {
                getSharedPreferences("krupas_legacy",0).edit().clear().apply();
                return;
            }
            Bundle b=i.getExtras();
            if(b==null)return;
            String title=SourceRouter.clean(first(b,"track","title","song"));
            String artist=SourceRouter.clean(first(b,"artist","ARTIST_NAME"));
            String state=first(b,"playing","playstate","state");
            boolean playing=!"false".equalsIgnoreCase(state) && !"0".equals(state) && !"paused".equalsIgnoreCase(state);
            getSharedPreferences("krupas_legacy",0).edit().putLong("seen",System.currentTimeMillis())
                    .putString("title",title).putString("artist",artist).putString("pkg",i.getPackage()==null?"legacy":i.getPackage())
                    .putBoolean("playing",playing).apply();
        }
    };
    private static String first(Bundle b,String... keys){for(String k:keys){Object v=b.get(k);if(v!=null)return String.valueOf(v);}return "";}
    private void registerMusicReceiver(){
        IntentFilter f=new IntentFilter();
        for(String a:new String[]{"com.android.music.metachanged","com.android.music.playstatechanged",
                "com.android.music.playbackcomplete","com.android.music.queuechanged",
                "com.htc.music.metachanged","com.miui.player.metachanged","fm.last.android.metachanged"})f.addAction(a);
        try{
            if(Build.VERSION.SDK_INT>=33)registerReceiver(musicReceiver,f,Context.RECEIVER_EXPORTED);
            else registerReceiver(musicReceiver,f);
            registered=true;
        }catch(Exception e){diag("receiver_error",e.toString());}
    }
}



