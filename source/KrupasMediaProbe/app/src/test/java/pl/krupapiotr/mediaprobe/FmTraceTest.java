package pl.krupapiotr.mediaprobe;
import org.junit.Test;
import static org.junit.Assert.*;
public class FmTraceTest {
    @Test public void capturesOnlyShortTunerStatusFrames(){
        assertTrue(FmTrace.tunerStatus(0xB4,4));
        assertTrue(FmTrace.tunerStatus(0xB0,2));
        assertFalse(FmTrace.tunerStatus(0xB6,9));
        assertFalse(FmTrace.tunerStatus(0xA0,3));
        assertFalse(FmTrace.tunerStatus(0xB4,33));
    }
}
