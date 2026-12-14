package pl.krupapiotr.mediaprobe;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.SystemClock;
public final class BootReceiver extends BroadcastReceiver {
    private static long lastRequest=-30000L;
    private static String lastRecorded="";
    static boolean enabled(Context c){return c.getSharedPreferences("krupas_config",0).getBoolean("auto",true);}
    static void record(Context c,String message){
        c.getSharedPreferences("krupas_diag",0).edit().putString("autostart",message).apply();
        if(!message.equals(lastRecorded)){lastRecorded=message;AccessHealth.event(c,message);}
    }
    @Override public void onReceive(Context c,Intent i){
        if(i==null)return;
        String a=i.getAction();
        if(!Intent.ACTION_BOOT_COMPLETED.equals(a)&&!Intent.ACTION_MY_PACKAGE_REPLACED.equals(a))return;
        record(c,"BOOT "+a);
        startBridge(c,a);
    }
    static void startBridge(Context c,String trigger){
        if(!enabled(c)){record(c,"AUTOSTART_DISABLED "+trigger);return;}
        RecoveryScheduler.ensure(c);
        if(MediaBridgeService.requestBleRecovery()){
            // Do not hide the fact that a system trigger reached an existing service.
            if(!trigger.endsWith("WATCHDOG") || !c.getSharedPreferences("krupas_diag",0).contains("autostart"))
                record(c,"BRIDGE_ACTIVE "+trigger);
            return;
        }
        long now=SystemClock.elapsedRealtime();
        if(now-lastRequest<2500L)return;
        lastRequest=now;
        record(c,"AUTOSTART_REQUEST "+trigger);
        try{
            Intent run=new Intent(c,MediaBridgeService.class).putExtra("bridge_trigger",trigger);
            if(Build.VERSION.SDK_INT>=26)c.startForegroundService(run);else c.startService(run);
        }catch(Exception e){
            record(c,"AUTOSTART_FAILED "+trigger+" "+e.getClass().getSimpleName());
            c.getSharedPreferences("krupas_diag",0).edit().putString("error","Auto: "+e).apply();
        }
    }
}
