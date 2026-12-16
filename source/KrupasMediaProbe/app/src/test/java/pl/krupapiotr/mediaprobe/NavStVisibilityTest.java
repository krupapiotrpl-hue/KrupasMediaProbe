package pl.krupapiotr.mediaprobe;
import org.junit.Test;
import static org.junit.Assert.*;
public class NavStVisibilityTest {
    private static final String P="com.navimods.radio", L="[AF, TA]";
    @Test public void visibleStThenStableAbsence() {
        NavStVisibility p=new NavStVisibility();
        assertEquals("",p.observe(0,P,"99.0",true,L,true,false,""));
        assertEquals("STEREO",p.observe(100,P,"99.0",true,L,true,true,""));
        assertEquals("",p.observe(200,P,"99.0",true,L,true,false,""));
        assertEquals("MONO",p.observe(1800,P,"99.0",true,L,true,false,""));
        assertEquals("STEREO",p.observe(2000,P,"99.0",true,L,true,true,""));
    }
    @Test public void positiveVisibleEvidenceOnBoundedScan() {
        NavStVisibility p=new NavStVisibility();
        assertEquals("STEREO",p.observe(100,P,"99.0",false,L,true,true,""));
        assertEquals("",p.observe(2000,P,"99.0",false,L,true,false,""));
    }
    @Test public void noFalseMonoOnIncompleteScreenOrRetune() {
        NavStVisibility p=new NavStVisibility();
        p.observe(100,P,"99.0",true,L,true,true,"");
        p.observe(200,P,"99.0",true,L,true,false,"");
        assertEquals("",p.observe(2000,P,"101.0",true,L,true,false,""));
        assertEquals("",p.observe(4000,P,"101.0",false,L,true,false,""));
        assertEquals("",p.observe(6000,P,"101.0",true,"[AF]",true,false,""));
        p.reset();
        assertEquals("",p.observe(8000,P,"101.0",true,L,true,false,""));
    }
}
