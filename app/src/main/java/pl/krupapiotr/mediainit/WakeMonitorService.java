package pl.krupapiotr.mediainit;
import android.app.*;
import android.content.*;
import android.os.*;

/** Independent foreground monitor, active only during explicitly armed one-shot test. */
public final class WakeMonitorService extends Service {
    private static final String CHANNEL="qf_wake_monitor";
    private static final long ARM_MS=30*60*1000L;
    private static final Handler h=new Handler(Looper.getMainLooper());
    private static boolean running;
    private boolean registered;
    private long e,u;
    static SharedPreferences prefs(Context c){return c.getSharedPreferences("wake",0);}
    static boolean valid(Context c){long age=System.currentTimeMillis()-prefs(c).getLong("armedWall",0);return prefs(c).getBoolean("armed",false)&&age>=0&&age<=ARM_MS;}
    static void start(Context c){if(!valid(c))return;try{c.startForegroundService(new Intent(c,WakeMonitorService.class));}catch(RuntimeException ex){QfDiagnosticService.note(c,"WAKE DIAG: start monitora zablokowany: "+ex.getClass().getSimpleName());}}
    static void stop(Context c){c.stopService(new Intent(c,WakeMonitorService.class));}
    static String status(Context c){SharedPreferences p=prefs(c);long t=p.getLong("lastWakeWall",0);return "Monitor WAKE: "+(running?"AKTYWNY":"NIEAKTYWNY")+"; uzbrojenie: "+(valid(c)?"TAK":"NIE")+"; ostatnie wybudzenie: "+(t==0?"brak":new java.text.SimpleDateFormat("HH:mm:ss",java.util.Locale.ROOT).format(new java.util.Date(t)));}
    static void screenEvent(Context c,boolean on){
        if(!valid(c))return;
        SharedPreferences p=prefs(c);long now=System.currentTimeMillis(),off=p.getLong("offWall",0);
        if(!on){if(off==0){p.edit().putLong("offWall",now).commit();QfDiagnosticService.note(c,"WAKE DIAG: SCREEN_OFF zapisany trwale");}}
        else if(off>0&&now-off>=1000&&now-off<=ARM_MS){p.edit().remove("offWall").putLong("pendingWall",now).putLong("lastWakeWall",now).commit();QfDiagnosticService.note(c,"WAKE DIAG: SCREEN_ON po wygaszeniu");}
        else if(off>0){p.edit().remove("offWall").commit();QfDiagnosticService.note(c,"WAKE DIAG: krótki lub nieważny cykl ekranu");}
    }
    private final BroadcastReceiver receiver=new BroadcastReceiver(){@Override public void onReceive(Context c,Intent i){if(Intent.ACTION_SCREEN_OFF.equals(i.getAction()))screenEvent(c,false);else if(Intent.ACTION_SCREEN_ON.equals(i.getAction()))screenEvent(c,true);}};
    private final Runnable tick=new Runnable(){public void run(){
        if(!valid(WakeMonitorService.this)){stopSelf();return;}
        long n=SystemClock.elapsedRealtime(),v=SystemClock.uptimeMillis(),gap=(n-e)-(v-u);e=n;u=v;
        PowerManager pm=(PowerManager)getSystemService(POWER_SERVICE);
        if(gap>=3000&&pm!=null&&pm.isInteractive()){long wall=System.currentTimeMillis();prefs(WakeMonitorService.this).edit().putLong("pendingWall",wall).putLong("lastWakeWall",wall).remove("offWall").commit();QfDiagnosticService.note(WakeMonitorService.this,"WAKE DIAG: przerwa uśpienia "+gap+" ms");}
        h.postDelayed(this,1000);
    }};
    @Override public void onCreate(){super.onCreate();
        NotificationManager nm=getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(CHANNEL,"QF WAKE – test",NotificationManager.IMPORTANCE_LOW));
        Intent open=new Intent(this,MainActivity.class);
        PendingIntent pi=PendingIntent.getActivity(this,0,open,PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        startForeground(2404,new Notification.Builder(this,CHANNEL).setContentTitle("QF MEDIA Init").setContentText("Jednorazowy test WAKE – tylko na postoju").setSmallIcon(android.R.drawable.ic_popup_sync).setContentIntent(pi).setOngoing(true).build());
        running=true;QfDiagnosticService.note(this,"WAKE DIAG: monitor start PID="+android.os.Process.myPid());
        IntentFilter f=new IntentFilter(Intent.ACTION_SCREEN_OFF);f.addAction(Intent.ACTION_SCREEN_ON);
        if(Build.VERSION.SDK_INT>=33)registerReceiver(receiver,f,Context.RECEIVER_NOT_EXPORTED);else registerReceiver(receiver,f);registered=true;
        PowerManager pm=(PowerManager)getSystemService(POWER_SERVICE);
        if(pm!=null&&!pm.isInteractive())screenEvent(this,false);
        e=SystemClock.elapsedRealtime();u=SystemClock.uptimeMillis();h.post(tick);
    }
    @Override public int onStartCommand(Intent i,int flags,int id){if(!valid(this)){stopSelf();return START_NOT_STICKY;}return START_STICKY;}
    @Override public void onDestroy(){running=false;h.removeCallbacks(tick);if(registered)unregisterReceiver(receiver);QfDiagnosticService.note(this,"WAKE DIAG: monitor stop");super.onDestroy();}
    @Override public IBinder onBind(Intent i){return null;}
}
