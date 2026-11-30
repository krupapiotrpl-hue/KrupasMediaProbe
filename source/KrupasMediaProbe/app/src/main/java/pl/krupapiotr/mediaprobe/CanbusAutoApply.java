package pl.krupapiotr.mediaprobe;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.graphics.Path;
import android.graphics.Rect;
import android.os.Build;
import android.content.Context;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityNodeInfo;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Explicitly armed, bounded test; verified-control gesture fallback, no boot trigger. */
final class CanbusAutoApply {
    private static final String QF="com.qf.vehicle";
    private static int stage;
    private static long deadline, next;
    private static String last="";
    private static boolean gesturePending;
    private static long generation;
    private CanbusAutoApply(){}
    static void arm(Context context) {
        generation++; gesturePending=false; stage=1; deadline=SystemClock.elapsedRealtime()+30000; next=0; last="";
        diag(context,"AUTO: OCZEKIWANIE NA EKRAN QF");
    }
    static void cancel(){stage=0; gesturePending=false; generation++;}
    private static void diag(Context c,String value) {
        if(value.equals(last))return;
        last=value;
        c.getSharedPreferences("krupas_diag",0).edit().putString("canbus_test",value).apply();
    }
    static void poll(AccessibilityService service) {
        if(stage==0)return;
        long now=SystemClock.elapsedRealtime();
        if(now>deadline) {
            diag(service,stage==3?"AUTO: OK NACISNIETE / powrot niepotwierdzony; sprawdz MEDIA":"AUTO: LIMIT CZASU / etap="+stage+" / "+last+" / bez dalszych klikniec");
            cancel();return;
        }
        if(now<next||gesturePending)return;
        try {
            AccessibilityNodeInfo root=service.getRootInActiveWindow();
            if(root==null||root.getPackageName()==null){diag(service,"AUTO: BRAK AKTYWNEGO OKNA / etap="+stage);return;}
            if(!QF.contentEquals(root.getPackageName())) {
                if(stage==3) {diag(service,"AUTO: OK NACISNIETE / opuszczono QF; sprawdz MEDIA");cancel();}
                else diag(service,"AUTO: OCZEKIWANIE NA QF / etap="+stage+" / "+root.getPackageName());
                return;
            }
            List<AccessibilityNodeInfo> nodes=new ArrayList<>();
            ArrayDeque<AccessibilityNodeInfo> queue=new ArrayDeque<>();
            queue.add(root);
            while(!queue.isEmpty()&&nodes.size()<600){
                AccessibilityNodeInfo n=queue.removeFirst();
                if(n.isVisibleToUser())nodes.add(n);
                for(int i=0;i<n.getChildCount();i++){
                    AccessibilityNodeInfo child=n.getChild(i);if(child!=null)queue.add(child);
                }
            }
            if(stage==1) {
                if(!contains(nodes,"simple")||!contains(nodes,"opel")||!contains(nodes,"zafira")
                   ||(!contains(nodes,"05-14")&&!contains(nodes,"05–14")&&!contains(nodes,"05 - 14"))) {
                    diag(service,"AUTO: NIE POTWIERDZONO SIMPLE/OPEL/ZAFIRA 05-14; brak klikniec");return;
                }
                AccessibilityNodeInfo target=unique(nodes,"op-ss-01");
                if(target==null){diag(service,"AUTO: BRAK JEDNOZNACZNEGO OP-SS-01");return;}
                if(click(target)){stage=2;next=now+400;diag(service,"AUTO: OP-SS-01 NACISNIETE");}
                else diag(service,"AUTO: OP-SS-01 ODRZUCIL ACTION_CLICK");
            } else if(stage==2) {
                boolean title=contains(nodes,"konfiguracja pojazdu")||contains(nodes,"vehicle configuration")||contains(nodes,"car configuration")||contains(nodes,"vehicle config")||contains(nodes,"car config")||contains(nodes,"konfiguracja samochodu");
                AccessibilityNodeInfo ok=byId(nodes,"android:id/button1");
                if(ok==null)ok=unique(nodes,"ok");
                AccessibilityNodeInfo negative=byId(nodes,"android:id/button2");
                boolean cancel=negative!=null||contains(nodes,"anuluj")||contains(nodes,"cancel");
                if(ok==null){diag(service,"AUTO: ETAP 2 / BRAK JEDNOZNACZNEGO OK / tytul="+title+" / anuluj="+cancel);return;}
                boolean namedOk="ok".equals(norm(ok.getText()))||"ok".equals(norm(ok.getContentDescription()));
                if(!namedOk||!cancel){diag(service,"AUTO: ETAP 2 / NIEPOTWIERDZONE OKNO / tytul="+title+" / anuluj="+cancel);return;}
                if(click(ok)){confirmed(service,"ACTION_CLICK");}
                else if(!tap(service,root,ok)){diag(service,"AUTO: ETAP 2 / OK ODRZUCIL KLIK I GEST");}
                else {diag(service,"AUTO: ETAP 2 / GEST OK WYSLANY");}
            }
        } catch(RuntimeException e){diag(service,"AUTO: BLAD "+e.getClass().getSimpleName());cancel();}
    }
    private static void confirmed(AccessibilityService service,String method){
        stage=3; long now=SystemClock.elapsedRealtime(); next=now+3000; deadline=now+14000;
        diag(service,"AUTO: OK NACISNIETE / "+method+" / oczekiwanie na QF");
    }
    private static AccessibilityNodeInfo byId(List<AccessibilityNodeInfo> nodes,String id){
        AccessibilityNodeInfo match=null;
        for(AccessibilityNodeInfo n:nodes)if(id.equals(n.getViewIdResourceName())){
            if(match!=null&&!match.equals(n))return null;
            match=n;
        }
        return match;
    }
    private static boolean tap(AccessibilityService service,AccessibilityNodeInfo root,AccessibilityNodeInfo ok){
        if(Build.VERSION.SDK_INT<24||!ok.isEnabled()||!ok.isVisibleToUser()||!QF.contentEquals(ok.getPackageName()==null?"":ok.getPackageName()))return false;
        Rect b=new Rect(), window=new Rect();
        ok.getBoundsInScreen(b); root.getBoundsInScreen(window);
        if(b.isEmpty()||window.isEmpty()||!window.contains(b))return false;
        AccessibilityNodeInfo current=service.getRootInActiveWindow();
        if(current==null||!root.equals(current)||!ok.refresh())return false;
        Rect fresh=new Rect();ok.getBoundsInScreen(fresh);
        if(!b.equals(fresh)||!ok.isVisibleToUser()||!ok.isEnabled())return false;
        Path path=new Path();path.moveTo(b.exactCenterX(),b.exactCenterY());
        GestureDescription g=new GestureDescription.Builder().addStroke(new GestureDescription.StrokeDescription(path,0,80)).build();
        final long token=generation;
        gesturePending=true;
        boolean sent=service.dispatchGesture(g,new AccessibilityService.GestureResultCallback(){
            @Override public void onCompleted(GestureDescription gesture){
                if(token!=generation||stage!=2)return;
                gesturePending=false; confirmed(service,"GEST");
            }
            @Override public void onCancelled(GestureDescription gesture){
                if(token!=generation||stage!=2)return;
                gesturePending=false;diag(service,"AUTO: GEST OK ANULOWANY");cancel();
            }
        },null);
        if(!sent)gesturePending=false;
        return sent;
    }
    private static String norm(CharSequence s){return s==null?"":s.toString().trim().toLowerCase(Locale.ROOT);}
    private static boolean contains(List<AccessibilityNodeInfo> nodes,String label){
        for(AccessibilityNodeInfo n:nodes)if(norm(n.getText()).contains(label)||norm(n.getContentDescription()).contains(label))return true;
        return false;
    }
    private static AccessibilityNodeInfo unique(List<AccessibilityNodeInfo> nodes,String label){
        AccessibilityNodeInfo match=null;
        for(AccessibilityNodeInfo n:nodes)if(label.equals(norm(n.getText()))||label.equals(norm(n.getContentDescription()))){
            if(match!=null&&!match.equals(n))return null;
            match=n;
        }
        return match;
    }
    private static boolean click(AccessibilityNodeInfo node) {
        for(int i=0;node!=null&&i<4;i++,node=node.getParent()){
            if(node.getPackageName()==null||!QF.contentEquals(node.getPackageName())||!node.isVisibleToUser())return false;
            if(node.isClickable()&&node.isEnabled())return node.performAction(AccessibilityNodeInfo.ACTION_CLICK);
        }
        return false;
    }
}
