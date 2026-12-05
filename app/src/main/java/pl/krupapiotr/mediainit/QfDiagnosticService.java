package pl.krupapiotr.mediainit;
import android.accessibilityservice.AccessibilityService;
import android.content.Context;
import android.graphics.Rect;
import android.os.*;
import android.view.accessibility.*;
import java.util.ArrayDeque;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public final class QfDiagnosticService extends AccessibilityService {
    private final QfWake wake=new QfWake();
    private final Runnable macroScan=new Runnable(){public void run(){try{wake.poll(QfDiagnosticService.this);QfMacro.poll(QfDiagnosticService.this);}catch(RuntimeException e){QfMacro.cancel(QfDiagnosticService.this,"Błąd makra: "+e.getClass().getSimpleName());}h.postDelayed(this,QfMacro.busy()?180:1000);}};
    private static final String QF="com.qf.vehicle";
    static volatile boolean connected;
    private static long until;
    private static String last="";
    private final Handler h=new Handler(Looper.getMainLooper());
    static boolean active(){return until>SystemClock.elapsedRealtime();}
    static String state(Context c){return active()?"Zapis aktywny: "+((until-SystemClock.elapsedRealtime()+999)/1000)+" s":"Zapis nieaktywny";}
    static void arm(Context c){until=SystemClock.elapsedRealtime()+180000;last="";c.getSharedPreferences("diag",0).edit().putString("log","QF MEDIA Init 0.2.4 — DIAGNOSTYKA\n").apply();note(c,"START diagnostyki QF");}
    static void stop(Context c){if(until!=0){until=0;note(c,"KONIEC zapisu");}}
    static synchronized void note(Context c,String x){
        android.content.SharedPreferences p=c.getSharedPreferences("diag",0);
        String old=p.getString("log","");
        String next=old+"\n"+new SimpleDateFormat("HH:mm:ss",Locale.ROOT).format(new Date())+" "+x+"\n";
        if(next.length()>96000)next=next.substring(next.length()-96000);
        p.edit().putString("log",next).commit();
    }
    private final Runnable scan=new Runnable(){public void run(){
        try{if(active())capture();else if(until!=0)stop(QfDiagnosticService.this);}catch(RuntimeException e){note(QfDiagnosticService.this,"BŁĄD: "+e.getClass().getSimpleName());stop(QfDiagnosticService.this);}
        h.postDelayed(this,700);
    }};
    @Override protected void onServiceConnected(){connected=true;wake.connect(this);h.removeCallbacks(scan);h.post(scan);h.removeCallbacks(macroScan);h.post(macroScan);}
    @Override public void onAccessibilityEvent(AccessibilityEvent event){try{QfMacro.event(this,event);}catch(RuntimeException e){QfMacro.cancel(this,"Błąd rejestracji: "+e.getClass().getSimpleName());}}
    @Override public void onInterrupt(){QfDiagnosticService.note(this,"WAKE DIAG: przerwanie dostępności"); QfWake.interrupted(this);QfMacro.cancel(this,"Przerwanie dostępności");stop(this);}
    @Override public void onDestroy(){connected=false;wake.disconnect(this);h.removeCallbacks(scan);h.removeCallbacks(macroScan);QfMacro.cancel(this,"Rozłączono dostępność");QfMacro.clearOverlay();stop(this);super.onDestroy();}
    private static String safe(CharSequence s){if(s==null)return "";String x=s.toString().replace('\n',' ').replace('\r',' ');return x.length()>160?x.substring(0,160):x;}
    private void capture(){
        AccessibilityNodeInfo root=getRootInActiveWindow();
        if(root==null)return;
        if(!QF.equals(safe(root.getPackageName()))){root.recycle();return;}
        ArrayDeque<AccessibilityNodeInfo> q=new ArrayDeque<>();q.add(root);
        StringBuilder b=new StringBuilder("EKRAN QF\n");int count=0;
        try{while(!q.isEmpty()&&count<450){
            AccessibilityNodeInfo n=q.remove();count++;
            try{
                if(!QF.equals(safe(n.getPackageName())))continue;
                if(n.isVisibleToUser()){
                    Rect r=new Rect();n.getBoundsInScreen(r);
                    boolean secret=n.isPassword()||n.isEditable();
                    String t=secret?"[pole edycji]":safe(n.getText());
                    String d=secret?"":safe(n.getContentDescription());
                    String id=safe(n.getViewIdResourceName());
                    b.append(safe(n.getClassName())).append(" id=").append(id).append(" text=").append(t).append(" desc=").append(d)
                    .append(" click=").append(n.isClickable()).append(" enabled=").append(n.isEnabled()).append(" selected=").append(n.isSelected()).append(" checked=").append(n.isChecked()).append(" bounds=").append(r.toShortString()).append('\n');
                }
                for(int i=0;i<n.getChildCount()&&q.size()<450;i++){AccessibilityNodeInfo ch=n.getChild(i);if(ch!=null)q.add(ch);}
            }finally{n.recycle();}
        }}finally{while(!q.isEmpty())q.remove().recycle();}
        String report=b.toString();
        if(!report.equals(last)){last=report;note(this,report);}
    }
}
