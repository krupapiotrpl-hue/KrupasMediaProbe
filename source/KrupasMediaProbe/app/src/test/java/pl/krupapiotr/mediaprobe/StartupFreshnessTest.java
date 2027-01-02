package pl.krupapiotr.mediaprobe;
import org.junit.Test;
import static org.junit.Assert.*;
public class StartupFreshnessTest {
    @Test public void cachedUiRejectedAfterWake(){
        StartupFreshness s=new StartupFreshness();
        assertTrue(s.begin(10000,100));assertFalse(s.accepts(9999,11000));
        assertTrue(s.accepts(10000,11000));assertFalse(s.accepts(11001,11000));
        assertFalse(s.begin(10500,600));assertTrue(s.begin(13000,3100));
        assertFalse(s.accepts(11000,14000));
    }
    @Test public void currentSessionWinsOverHiddenUi(){
        assertEquals("NEW",StartupFreshness.radioLabel("nav","nav",false,"OLD","NEW"));
        assertEquals("STATION",StartupFreshness.radioLabel("nav","nav",true,"STATION","RDS"));
        assertEquals("",StartupFreshness.radioLabel("other","nav",true,"OLD",""));
    }
    @Test public void visibleNavRadioRetuneRejectsPreviousSessionTitle(){
        String pkg = "com.navimods.radio";
        assertEquals("", StartupFreshness.radioLabel(pkg, pkg, true, "", "OLD"));
        assertEquals("NEW", StartupFreshness.radioLabel(pkg, pkg, true, "NEW", "OLD"));
        assertEquals("CURRENT", StartupFreshness.radioLabel(pkg, pkg, false, "", "CURRENT"));
    }
    @Test public void wakeResetsFmHold(){
        FmHoldPolicy f=new FmHoldPolicy();
        f.update(1,true,false,false);assertTrue(f.update(2,false,false,false));
        f.reset();assertFalse(f.update(3,false,false,false));
    }
}
