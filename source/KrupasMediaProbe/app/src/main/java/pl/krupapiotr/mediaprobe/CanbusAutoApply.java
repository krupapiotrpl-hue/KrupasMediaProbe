package pl.krupapiotr.mediaprobe;

import android.accessibilityservice.AccessibilityService;
import android.content.Context;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityNodeInfo;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Explicitly armed, bounded test; no gesture/coordinate fallback, no boot trigger. */
final class CanbusAutoApply {
    private static final String QF="com.qf.vehicle";
    private static int stage;
    private static long deadline, next;
    private static String last="";
    private CanbusAutoApply(){}
    static void arm(Context context) {
        stage=1; deadline=SystemClock.elapsedRealtime()+20000; next=0; last="";
        diag(context,"AUTO: OCZEKIWANIE NA EKRAN QF");
    }
    static void cancel(){stage=0;}
    private static void diag(Context c,String value) {
        if(value.equals(last))return;
        last=value;
        c.getSharedPreferences("krupas_diag",0).edit().putString("canbus_test",value).apply();
    }
    static void poll(AccessibilityService service) {
        if(stage==0)return;
        long now=SystemClock.elapsedRealtime();
        if(now>deadline) {
            diag(service,stage==3?"AUTO: OK NACISNIETE / powrot niepotwierdzony; sprawdz MEDIA":"AUTO: LIMIT CZASU / bez dalszych klikniec");
            cancel();return;
        }
        if(now<next)return;
        try {
            AccessibilityNodeInfo root=service.getRootInActiveWindow();
            if(root==null||root.getPackageName()==null)return;
            if(!QF.contentEquals(root.getPackageName())) {
                if(stage==3) {diag(service,"AUTO: OK NACISNIETE / opuszczono QF; sprawdz MEDIA");cancel();}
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
            } else if(stage==2) {
                if(!contains(nodes,"konfiguracja pojazdu")&&!contains(nodes,"vehicle configuration")&&!contains(nodes,"car configuration")) {
                    diag(service,"AUTO: OCZEKIWANIE NA OKNO KONFIGURACJI");return;
                }
                if(!contains(nodes,"anuluj")&&!contains(nodes,"cancel"))return;
                AccessibilityNodeInfo ok=unique(nodes,"ok");
                if(ok!=null&&click(ok)){stage=3;next=now+3000;deadline=now+14000;diag(service,"AUTO: OK NACISNIETE / oczekiwanie na QF");}
            }
        } catch(RuntimeException e){diag(service,"AUTO: BLAD "+e.getClass().getSimpleName());cancel();}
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
