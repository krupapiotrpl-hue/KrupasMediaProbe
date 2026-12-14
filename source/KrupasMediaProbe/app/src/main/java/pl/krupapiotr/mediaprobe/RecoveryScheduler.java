package pl.krupapiotr.mediaprobe;
import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.os.SystemClock;
public final class RecoveryScheduler extends JobService {
    private static final int JOB=70639;
    private static long lastEnsure=-60000L;
    static void ensure(Context c){
        if(!BootReceiver.enabled(c))return;
        long now=SystemClock.elapsedRealtime();
        if(now-lastEnsure<30000L)return;
        lastEnsure=now;
        String status;
        try{
            JobScheduler jobs=(JobScheduler)c.getSystemService(Context.JOB_SCHEDULER_SERVICE);
            if(jobs==null)status="JOB UNAVAILABLE";
            else if(hasJob(jobs))status="JOB READY";
            else {
                JobInfo job=new JobInfo.Builder(JOB,new ComponentName(c,RecoveryScheduler.class))
                    .setPeriodic(15*60*1000L).setPersisted(true).build();
                status=jobs.schedule(job)==JobScheduler.RESULT_SUCCESS?"JOB READY":"JOB FAILED";
            }
        }catch(Exception e){status="JOB "+e.getClass().getSimpleName();}
        String scan=BleWakeReceiver.arm(c);
        c.getSharedPreferences("krupas_diag",0).edit().putString("recovery_scheduler",status+" / "+scan).apply();
    }
    private static boolean hasJob(JobScheduler jobs){for(JobInfo j:jobs.getAllPendingJobs())if(j.getId()==JOB)return true;return false;}
    @Override public boolean onStartJob(JobParameters p){
        BootReceiver.startBridge(this,"JOB_WATCHDOG");
        return false;
    }
    @Override public boolean onStopJob(JobParameters p){return true;}
}
