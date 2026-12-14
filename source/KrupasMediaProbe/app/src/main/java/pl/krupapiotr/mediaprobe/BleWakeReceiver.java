package pl.krupapiotr.mediaprobe;
import android.Manifest;
import android.app.PendingIntent;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothManager;
import android.bluetooth.le.BluetoothLeScanner;
import android.bluetooth.le.ScanFilter;
import android.bluetooth.le.ScanSettings;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.ParcelUuid;
import android.os.SystemClock;
import java.util.Arrays;
public final class BleWakeReceiver extends BroadcastReceiver {
    private static final String ACTION="pl.krupapiotr.mediaprobe.BLE_WAKE";
    private static boolean armed;
    private static BluetoothLeScanner registeredScanner;
    private static long lastWake=-60000L;
    static String arm(Context c){
        if(Build.VERSION.SDK_INT<26)return "SCAN PI N/A";
        if(c.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)!=PackageManager.PERMISSION_GRANTED ||
            (Build.VERSION.SDK_INT>=29 && c.checkSelfPermission(Manifest.permission.ACCESS_BACKGROUND_LOCATION)!=PackageManager.PERMISSION_GRANTED))
            return "SCAN PI BRAK UPRAWNIEŃ";
        try{
            BluetoothManager m=(BluetoothManager)c.getSystemService(Context.BLUETOOTH_SERVICE);
            BluetoothAdapter a=m==null?null:m.getAdapter();
            if(a==null||!a.isEnabled()){armed=false;registeredScanner=null;return "SCAN PI BT OFF";}
            BluetoothLeScanner s=a.getBluetoothLeScanner();
            if(s==null)return "SCAN PI BRAK SKANERA";
            if(armed&&s==registeredScanner)return "SCAN PI READY";
            int flags=PendingIntent.FLAG_UPDATE_CURRENT;
            if(Build.VERSION.SDK_INT>=31)flags|=PendingIntent.FLAG_MUTABLE;
            PendingIntent pi=PendingIntent.getBroadcast(c,70639,new Intent(c,BleWakeReceiver.class).setAction(ACTION),flags);
            // Replace any registration surviving process death; explicit PI is scoped to our receiver.
            try{s.stopScan(pi);}catch(Exception ignored){}
            int result=s.startScan(Arrays.asList(
                new ScanFilter.Builder().setDeviceName("ZAFIRA-DISPLAY").build(),
                new ScanFilter.Builder().setDeviceName("ZAFIRA-TELEMETRY").build(),
                new ScanFilter.Builder().setServiceUuid(ParcelUuid.fromString("6fbd0001-7c40-4a16-93c5-6c0c70696f74")).build(),
                new ScanFilter.Builder().setServiceUuid(ParcelUuid.fromString("6fbd1001-7c40-4a16-93c5-6c0c70696f74")).build()),
                new ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_POWER).setReportDelay(5000L).build(),pi);
            armed=result==0;registeredScanner=armed?s:null;
            return armed?"SCAN PI READY":"SCAN PI ERROR "+result;
        }catch(Exception e){armed=false;registeredScanner=null;return "SCAN PI "+e.getClass().getSimpleName();}
    }
    @Override public void onReceive(Context c,Intent i){
        if(i==null||!ACTION.equals(i.getAction())||!BootReceiver.enabled(c))return;
        int err=i.getIntExtra(BluetoothLeScanner.EXTRA_ERROR_CODE,0);
        if(err!=0){armed=false;registeredScanner=null;AccessHealth.event(c,"SCAN PI ERROR "+err);return;}
        java.util.ArrayList<?> results=i.getParcelableArrayListExtra(BluetoothLeScanner.EXTRA_LIST_SCAN_RESULT);
        if(results==null||results.isEmpty()||MediaBridgeService.isRunning())return;
        long now=SystemClock.elapsedRealtime();
        if(now-lastWake<15000L)return;
        lastWake=now;
        BootReceiver.startBridge(c,"BLE_PENDING_INTENT");
    }
}
