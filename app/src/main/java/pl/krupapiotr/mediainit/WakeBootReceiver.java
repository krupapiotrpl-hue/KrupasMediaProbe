package pl.krupapiotr.mediainit;
import android.content.*;
public final class WakeBootReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c,Intent i){
        if(!Intent.ACTION_BOOT_COMPLETED.equals(i.getAction()))return;
        QfDiagnosticService.note(c,"WAKE DIAG: BOOT_COMPLETED PID="+android.os.Process.myPid());
        if(WakeMonitorService.valid(c)){long wall=System.currentTimeMillis();WakeMonitorService.prefs(c).edit().putLong("pendingWall",wall).putLong("lastWakeWall",wall).commit();WakeMonitorService.start(c);}
    }
}
