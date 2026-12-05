package pl.krupapiotr.mediainit;
import android.accessibilityservice.AccessibilityService;
import android.content.Context;
import android.os.SystemClock;
import android.view.accessibility.*;
import android.widget.Toast;
import java.util.*;
import java.security.MessageDigest;
import java.nio.charset.StandardCharsets;
import org.json.*;

/** Explicitly armed local QF-only click recorder and bounded test. No gestures or wake trigger. */
final class QfMacro {
    private static final String PKG="com.qf.vehicle";
    private static final int MAX=40;
    private static int mode=0,index=0;
    private static long until=0, stepLimit=0, readyAt=0, lastClick=0;
    private static boolean entered=false, announced=false;
    private static JSONArray draft=new JSONArray(), replay=new JSONArray();
    private static Snapshot cached=null;
    private QfMacro(){}
    static boolean busy(){return mode!=0;}
    private static long now(){return SystemClock.elapsedRealtime();}
    private static android.content.SharedPreferences prefs(Context c){return c.getSharedPreferences("macro",0);}
    private static void status(Context c,String s){prefs(c).edit().putString("status",s).apply();QfDiagnosticService.note(c,s);}
    static String status(Context c){return prefs(c).getString("status","Makro: brak nagrania");}
    static void startRecord(Context c){
        if(busy()){status(c,"Najpierw zakończ bieżący tryb");return;}
        draft=new JSONArray();cached=null;mode=1;until=now()+180000;
        status(c,"NAGRYWANIE: przejdź do QF i klikaj powoli (minimum 1 s pomiędzy krokami).");
    }
    static void finishRecord(Context c){
        if(mode!=1){status(c,"Brak aktywnego nagrania do zapisania");return;}
        mode=0;cached=null;
        if(draft.length()==0){status(c,"Brak wykrytych kliknięć; poprzednie makro pozostaje");return;}
        prefs(c).edit().putString("saved",draft.toString()).apply();
        status(c,"Zapisano "+draft.length()+" kroków. Sprawdź podgląd.");
    }
    static void cancel(Context c,String why){
        if(mode==0)return;mode=0;cached=null;announced=false;
        status(c,why+" — zatrzymano; poprzednie zapisane makro pozostaje");
    }
    private static JSONArray saved(Context c){try{return new JSONArray(prefs(c).getString("saved","[]"));}catch(JSONException e){return new JSONArray();}}
    static String preview(Context c){
        JSONArray a=saved(c);if(a.length()==0)return "Brak zapisanych kroków.";
        StringBuilder b=new StringBuilder();
        for(int i=0;i<a.length();i++){JSONObject o=a.optJSONObject(i);if(o!=null)b.append(i+1).append(". ").append(o.optString("label")).append('\n');}
        return b.toString();
    }
    static void startReplay(Context c){
        if(busy()){status(c,"Najpierw zakończ bieżący tryb");return;}
        replay=saved(c);if(replay.length()==0){status(c,"Brak makra");return;}
        mode=2;index=0;entered=false;announced=false;until=now()+90000;stepLimit=until;readyAt=0;
        status(c,"TEST UZBROJONY: przejdź do pierwszego ekranu QF");
    }
    static void onAppVisible(Context c){if(mode==2&&entered)cancel(c,"Powrót do aplikacji");}
    private static String str(CharSequence s){return s==null?"":s.toString();}
    private static String norm(CharSequence s){return str(s).trim();}
    private static boolean allowed(AccessibilityNodeInfo n){return n!=null&&PKG.equals(str(n.getPackageName()))&&n.isVisibleToUser();}
    private static String selector(AccessibilityNodeInfo n){
        if(!allowed(n)||n.isPassword()||n.isEditable())return "";
        String id=norm(n.getViewIdResourceName()),t=norm(n.getText()),d=norm(n.getContentDescription());
        if(id.isEmpty()&&t.isEmpty()&&d.isEmpty())return "";
        return str(n.getClassName())+"\u001f"+id+"\u001f"+t+"\u001f"+d;
    }
    private static String label(AccessibilityNodeInfo n){
        String t=norm(n.getText()),d=norm(n.getContentDescription()),id=norm(n.getViewIdResourceName());
        return !t.isEmpty()?t:!d.isEmpty()?d:id;
    }
    private static String hash(String s){
        try{byte[] bytes=MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8));StringBuilder b=new StringBuilder();for(byte x:bytes)b.append(String.format(Locale.ROOT,"%02x",x&255));return b.toString();}
        catch(Exception e){throw new IllegalStateException(e);}
    }
    private static final class Snapshot{
        final String screen;final Map<String,Integer> counts;
        Snapshot(String s,Map<String,Integer> c){screen=s;counts=c;}
        boolean unique(String k){return counts.getOrDefault(k,0)==1;}
    }
    private static Snapshot snapshot(AccessibilityNodeInfo root){
        if(!allowed(root))return null;
        TreeMap<String,Integer> counts=new TreeMap<>();
        ArrayDeque<AccessibilityNodeInfo> q=new ArrayDeque<>();q.add(AccessibilityNodeInfo.obtain(root));
        ArrayList<String> parts=new ArrayList<>();int count=0;
        try{while(!q.isEmpty()){
            if(++count>600)return null;
            AccessibilityNodeInfo n=q.remove();
            try{if(!allowed(n))continue;
                String key=selector(n);
                if(!key.isEmpty()){
                    counts.put(key,counts.getOrDefault(key,0)+1);
                    parts.add(key+"|"+n.isEnabled()+"|"+n.isSelected()+"|"+n.isChecked()+"|"+n.isClickable());
                }
                for(int i=0;i<n.getChildCount();i++){AccessibilityNodeInfo ch=n.getChild(i);if(ch!=null)q.add(ch);}
            }finally{n.recycle();}
        }}finally{while(!q.isEmpty())q.remove().recycle();}
        Collections.sort(parts);
        return new Snapshot(hash(String.join("\n",parts)),counts);
    }
    static void event(AccessibilityService s,AccessibilityEvent e){
        if(mode!=1||e==null||e.getEventType()!=AccessibilityEvent.TYPE_VIEW_CLICKED||!PKG.equals(str(e.getPackageName())))return;
        if(now()>until){cancel(s,"Limit nagrywania");return;}
        AccessibilityNodeInfo n=e.getSource();
        if(n==null){cancel(s,"Kliknięcie bez dostępnego elementu");return;}
        try{
            String k=selector(n);String name=label(n);
            if(k.isEmpty()||cached==null||!cached.unique(k)||draft.length()>=MAX||!n.isEnabled()){
                cancel(s,"Nie można bezpiecznie zapisać kliknięcia: "+name);return;
            }
            if(lastClick!=0&&now()-lastClick<450&&draft.length()>0){cancel(s,"Kliknięcia zbyt szybkie; nagraj ponownie");return;}
            JSONObject step=new JSONObject();step.put("key",k);step.put("screen",cached.screen);step.put("label",name);
            draft.put(step);lastClick=now();cached=null;
            status(s,"NAGRANO "+draft.length()+": "+name);
        }catch(JSONException ex){cancel(s,"Błąd zapisu");}finally{n.recycle();}
    }
    static void poll(AccessibilityService s){
        if(!busy())return;
        long t=now();if(t>until){cancel(s,"Limit czasu");return;}
        AccessibilityNodeInfo root=s.getRootInActiveWindow();
        if(root==null){if(mode==2&&entered&&t>stepLimit)cancel(s,"Brak ekranu");return;}
        try{
            if(!allowed(root)){cached=null;if(mode==2&&entered)cancel(s,"Opuszczono QF");return;}
            Snapshot snap=snapshot(root);
            if(mode==1){cached=snap;return;}
            JSONObject step=replay.optJSONObject(index);
            if(step==null){cancel(s,"Niepoprawny krok");return;}
            String key=step.optString("key");
            boolean match=snap!=null&&snap.screen.equals(step.optString("screen"))&&snap.unique(key);
            if(!match){
                announced=false;
                if(entered&&t>stepLimit)cancel(s,"Nie rozpoznano ekranu dla kroku "+(index+1));
                return;
            }
            if(!entered){entered=true;stepLimit=t+10000;}
            if(t<readyAt)return;
            if(!announced){
                announced=true;readyAt=t+1000;
                Toast.makeText(s,"Test "+(index+1)+": "+step.optString("label"),Toast.LENGTH_SHORT).show();
                return;
            }
            if(!clickUnique(root,key)){cancel(s,"Kliknięcie odrzucone: "+step.optString("label"));return;}
            index++;announced=false;
            if(index>=replay.length()){
                mode=0;status(s,"TEST: wykonano "+index+" żądań kliknięcia; sprawdź MEDIA ręcznie");return;
            }
            readyAt=t+1300;stepLimit=t+10000;
            status(s,"TEST: krok "+index+" wykonany; oczekiwanie na kolejny ekran");
        }finally{root.recycle();}
    }
    private static boolean clickUnique(AccessibilityNodeInfo root,String key){
        ArrayDeque<AccessibilityNodeInfo> q=new ArrayDeque<>();q.add(AccessibilityNodeInfo.obtain(root));
        AccessibilityNodeInfo target=null;int count=0;
        try{
            while(!q.isEmpty()){
                if(++count>600)return false;
                AccessibilityNodeInfo n=q.remove();
                try{
                    if(!allowed(n))continue;
                    if(key.equals(selector(n))){
                        if(target!=null)return false;
                        target=AccessibilityNodeInfo.obtain(n);
                    }
                    for(int i=0;i<n.getChildCount();i++){AccessibilityNodeInfo c=n.getChild(i);if(c!=null)q.add(c);}
                }finally{n.recycle();}
            }
            if(target==null||!target.refresh())return false;
            for(int i=0;i<4&&target!=null;i++){
                if(!allowed(target)||!target.isEnabled()||target.isPassword()||target.isEditable())return false;
                if(target.isClickable())return target.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                AccessibilityNodeInfo p=target.getParent();target.recycle();target=p;
            }
            return false;
        }finally{if(target!=null)target.recycle();while(!q.isEmpty())q.remove().recycle();}
    }
}
