package pl.krupapiotr.mediaprobe;
import java.util.Arrays;
public class QfCallSignalTest {
    @org.junit.Test public void replay(){main(null);}
    private static void check(boolean ok){if(!ok)throw new AssertionError();}
    public static void main(String[] args){
        QfCallSignal q=new QfCallSignal();
        String sys="com.android.systemui",bt="com.qf.bluetooth";
        for(int i=1;i<100;i++){
            q.observe(i*2000,sys,Arrays.asList("12:30"),false,false);
            q.observe(i*2000,bt,Arrays.asList("Bluetooth"),false,false);
            check(q.evidence(i*2000,false).isEmpty()&&!q.hold(i*2000,false,false));
        }
        q.clear();
        for(int i=0;i<3;i++)q.observe(1000+i*2000,bt,Arrays.asList("05:5"+(2+i*2)),false,false);
        check(!q.evidence(5000,false).isEmpty());
        check(q.evidence(5000,true).isEmpty());
        CallStatusTracker t=new CallStatusTracker();
        check(t.update(5000,true,0));
        for(long n=7000;n<49000;n+=2000){
            q.observe(n,bt,Arrays.asList("Bluetooth"),false,false);
            check(t.update(n,false,0,false,false,q.hold(n,true,false)));
        }
        check(!t.update(51000,false,0,false,false,q.hold(51000,true,false)));
        q.observe(52000,sys,Arrays.asList("com.android.systemui:id/ongoing_call_chip"),false,false);
        check(!q.evidence(52000,false).isEmpty());
        q.observe(53000,sys,Arrays.asList("Call ended"),false,true);
        check(q.evidence(53000,false).isEmpty());
        check(!q.hold(53000,true,false));
    }
}
