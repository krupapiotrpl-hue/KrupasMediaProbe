package pl.krupapiotr.mediainit;
import android.accessibilityservice.AccessibilityService;
import android.app.KeyguardManager;
import android.content.*;
import android.content.pm.*;
import android.media.AudioManager;
import android.os.*;
import android.provider.Settings;
import android.view.accessibility.AccessibilityNodeInfo;

/** One explicitly armed wake test, never a periodic CAN configuration loop. */
final class QfWake {
    private static final long ARM_MS=30*60*1000L;
    private static final String QF="com.qf.vehicle";
    private boolean registered,seenOff;
    private long offAt,elapsed,uptime;
    private static long due,deadline;
    private static boolean opening,autoReplay,openedFromHome;
    private static int stage;
    private static android.content.SharedPreferences p(Context c){return c.getSharedPreferences("wake",0);}
    private static long now(){return SystemClock.elapsedRealtime();}
    private static int boot(Context c){return Settings.Global.getInt(c.getContentResolver(),"boot_count",-1);}
    private static boolean armed(Context c){return p(c).getBoolean("armed",false);}
    static void note(Context c,String v){p(c).edit().putString("status",v).apply();QfDiagnosticService.note(c,"WAKE: "+v);}
    static String status(Context c){return "AUTO: "+p(c).getString("status","wyłączony");}
    static void arm(Context c){
        if(QfMacro.busy()||stage!=0||autoReplay){note(c,"Najpierw zakończ aktywne makro");return;}
        if(!QfMacro.canReplay(c)){note(c,"Brak kompletnego makra");return;}
        p(c).edit().putBoolean("armed",true).putInt("boot",boot(c)).putLong("armedWall",System.currentTimeMillis()).remove("offWall").remove("pendingWall").commit();
        WakeMonitorService.start(c);
        note(c,"Uzbrojony jeden kolejny start/wybudzenie (maks. 30 min). Tylko na postoju.");
    }
    static void disarm(Context c,String why){
        boolean active=armed(c)||stage!=0||autoReplay;
        p(c).edit().putBoolean("armed",false).remove("offWall").remove("pendingWall").commit();
        WakeMonitorService.stop(c);
        stage=0;opening=false;openedFromHome=false;
        if(autoReplay){autoReplay=false;QfMacro.cancel(c,why);}
        if(active)note(c,why);
    }
    private boolean valid(Context c){
        long age=System.currentTimeMillis()-p(c).getLong("armedWall",0);
        if(age<0||age>ARM_MS){disarm(c,"Upłynął czas uzbrojenia");return false;}
        return armed(c);
    }
    private void trigger(Context c,String reason){
        if(!armed(c)||!valid(c)||stage!=0||autoReplay)return;
        p(c).edit().putBoolean("armed",false).apply();
        if(QfMacro.busy()){note(c,"Pominięto wybudzenie: inne makro aktywne");return;}
        due=now()+6000;deadline=due+18000;stage=1;opening=false;openedFromHome=false;
        note(c,"Wykryto "+reason+"; jednorazowy test po 6 s");
    }
    private final BroadcastReceiver screen=new BroadcastReceiver(){
        @Override public void onReceive(Context c,Intent i){
            if(Intent.ACTION_SCREEN_OFF.equals(i.getAction())){
                seenOff=true;offAt=now();
                WakeMonitorService.screenEvent(c,false);
                if(stage!=0||autoReplay)disarm(c,"Ekran zgasł – przerwano test");
            }else if(Intent.ACTION_SCREEN_ON.equals(i.getAction())){
                WakeMonitorService.screenEvent(c,true);
                boolean wasOff=seenOff;seenOff=false;
                if(wasOff&&now()-offAt>=1000)trigger(c,"SCREEN_ON");
            }
        }
    };
    void connect(AccessibilityService s){
        if(!registered){IntentFilter f=new IntentFilter();f.addAction(Intent.ACTION_SCREEN_OFF);f.addAction(Intent.ACTION_SCREEN_ON);
            if(Build.VERSION.SDK_INT>=33)s.registerReceiver(screen,f,Context.RECEIVER_NOT_EXPORTED);else s.registerReceiver(screen,f);
            registered=true;
        }
        elapsed=now();uptime=SystemClock.uptimeMillis();
        QfDiagnosticService.note(s,"WAKE DIAG: dostępność połączona, PID="+android.os.Process.myPid()+", boot="+boot(s));
        PowerManager pm=(PowerManager)s.getSystemService(Context.POWER_SERVICE);seenOff=pm!=null&&!pm.isInteractive();offAt=elapsed;
        if(armed(s)&&valid(s)){
            int old=p(s).getInt("boot",-1),cur=boot(s);
            if(old>=0&&cur>=0&&old!=cur)trigger(s,"restart Androida");
            else { note(s,"Uzbrojony; usługa dostępności połączona, oczekuję wybudzenia"); WakeMonitorService.start(s); }
        }
    }
    void disconnect(AccessibilityService s){
        QfDiagnosticService.note(s,"WAKE DIAG: dostępność rozłączona");
        if(registered){try{s.unregisterReceiver(screen);}catch(IllegalArgumentException ignored){}registered=false;}
        if(stage!=0||autoReplay)disarm(s,"Usługa rozłączona w trakcie automatyki");
    }
    private static String foreground(AccessibilityService s){
        AccessibilityNodeInfo r=s.getRootInActiveWindow();if(r==null)return "";
        try{return r.getPackageName()==null?"":r.getPackageName().toString();}finally{r.recycle();}
    }
    private static boolean home(Context c,String pkg){
        Intent i=new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
        ResolveInfo r=c.getPackageManager().resolveActivity(i,PackageManager.MATCH_DEFAULT_ONLY);
        return r!=null&&r.activityInfo!=null&&!pkg.isEmpty()&&pkg.equals(r.activityInfo.packageName)&&!pkg.equals("android");
    }
    private static boolean available(Context c){
        PowerManager pm=(PowerManager)c.getSystemService(Context.POWER_SERVICE);
        KeyguardManager km=(KeyguardManager)c.getSystemService(Context.KEYGUARD_SERVICE);
        AudioManager am=(AudioManager)c.getSystemService(Context.AUDIO_SERVICE);
        return pm!=null&&pm.isInteractive()&&km!=null&&!km.isKeyguardLocked()&&am!=null&&am.getMode()==AudioManager.MODE_NORMAL;
    }
    void poll(AccessibilityService s){
        long t=now(),u=SystemClock.uptimeMillis();
        long suspended=(t-elapsed)-(u-uptime);elapsed=t;uptime=u;
        if(armed(s)&&valid(s)){
            long pending=p(s).getLong("pendingWall",0), off=p(s).getLong("offWall",0), wall=System.currentTimeMillis();
            PowerManager power=(PowerManager)s.getSystemService(Context.POWER_SERVICE);
            if(pending>0 && wall>=pending && wall-pending<=60000 && power!=null && power.isInteractive())trigger(s,"zapisane wybudzenie monitora");
            else if(off>0 && wall-off>=1000 && wall-off<=ARM_MS && power!=null && power.isInteractive())trigger(s,"wznowienie po zapisanym wygaszeniu");
            else if(suspended>=3000 && power!=null && power.isInteractive())trigger(s,"wznowienie po uśpieniu");
        }
        if(autoReplay){
            if(!available(s)){disarm(s,"Wybudzenie przerwane / połączenie audio");return;}
            if(!QfMacro.busy()){autoReplay=false;openedFromHome=false;note(s,"Makro zakończone lub przerwane; sprawdź raport");}
            return;
        }
        if(stage==0)return;
        if(t>deadline){stage=0;opening=false;note(s,"Timeout: ekran początkowy niepotwierdzony. Test rozbrojony.");return;}
        if(t<due)return;
        if(!available(s)){stage=0;note(s,"Pominięto: ekran nieaktywny, blokada lub rozmowa");return;}
        if(QfMacro.busy()){stage=0;note(s,"Pominięto: inne makro aktywne");return;}
        String pkg=foreground(s);
        if(QF.equals(pkg)&&QfMacro.matchesFirst(s)){
            stage=0;autoReplay=true;QfMacro.startReplay(s);note(s,"Uruchomiono zapisane makro po wybudzeniu");return;
        }
        if(opening){if(!pkg.isEmpty()&&!QF.equals(pkg)&&!home(s,pkg)){stage=0;note(s,"Przerwano: użytkownik zmienił aplikację");}return;}
        if(!home(s,pkg)){stage=0;note(s,"Pominięto: nie jest to pulpit ani właściwy ekran QF ("+pkg+")");return;}
        try{
            ComponentName target=new ComponentName(QF,"com.qf.vehicle.activities.CarTypeActivity");
            ActivityInfo info=s.getPackageManager().getActivityInfo(target,0);
            if(!info.exported||!info.enabled||(info.permission!=null&&s.checkSelfPermission(info.permission)!=PackageManager.PERMISSION_GRANTED)){
                stage=0;note(s,"Ekran CANBUS niedostępny");return;
            }
            s.startActivity(new Intent(Intent.ACTION_MAIN).setComponent(target).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            opening=true;openedFromHome=true;note(s,"Otwarto CANBUS, sprawdzam zgodność pierwszego ekranu");
        }catch(Exception e){stage=0;opening=false;note(s,"Nie można otworzyć CANBUS: "+e.getClass().getSimpleName());}
    }
    static void interrupted(Context c){if(stage!=0||autoReplay)disarm(c,"Przerwanie dostępności podczas makra");}
    static void completed(AccessibilityService s){
        if(!autoReplay)return;
        autoReplay=false;stage=0;opening=false;
        if(openedFromHome&&QF.equals(foreground(s)))s.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME);
        openedFromHome=false;note(s,"Makro wykonane; automat rozbrojony. Sprawdź zakładkę MEDIA.");
    }
}
