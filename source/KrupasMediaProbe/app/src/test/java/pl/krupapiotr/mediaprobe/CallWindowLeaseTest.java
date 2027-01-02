package pl.krupapiotr.mediaprobe;
import org.junit.Test;
import static org.junit.Assert.*;
public class CallWindowLeaseTest {
    @Test public void neverStartsFromGeometryAlone() {
        CallWindowLease w=new CallWindowLease();
        w.observe(1000,"systemui:2",false,true);
        assertFalse(w.fresh(1000));
        CallStatusTracker c=new CallStatusTracker();
        assertFalse(c.update(1000,false,0,false,false,false,true));
    }
    @Test public void confirmedSamePanelRenewsBeyond45Seconds() {
        CallWindowLease w=new CallWindowLease(); CallStatusTracker c=new CallStatusTracker();
        w.observe(1000,"systemui:2",true,true); assertTrue(c.update(1000,true,0));
        for(long n=3000;n<180000;n+=2000){
            w.beginScan(); w.observe(n,"systemui:2",false,true); assertTrue(w.fresh(n));
            assertTrue(c.update(n,false,0,false,false,false,w.fresh(n)));
        }
        w.beginScan(); w.observe(181000,"systemui:3",false,true); assertFalse(w.fresh(181000));
        assertTrue(c.update(190000,false,0,false,false,false,false));
        assertFalse(c.update(224000,false,0,false,false,false,false));
    }
    @Test public void explicitEndBeatsVisiblePanel() {
        CallStatusTracker c=new CallStatusTracker();
        assertTrue(c.update(1000,true,0));
        assertFalse(c.update(3000,false,3000,false,false,false,true));
        assertFalse(c.update(4000,false,3000,false,false,false,true));
    }
}
