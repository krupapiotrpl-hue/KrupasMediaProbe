package pl.krupapiotr.mediaprobe;
import org.junit.Test;
import static org.junit.Assert.*;
public class FmTraceTest {
    @Test public void candidatesAreSeparateFromDecoder(){
        assertTrue(FmTrace.extraCandidate(0xB6,2));
        assertTrue(FmTrace.extraCandidate(0xBF,8));
        assertFalse(FmTrace.extraCandidate(0xB5,2));
        assertFalse(FmTrace.extraCandidate(0xB6,9));
        assertFalse(FmTrace.extraCandidate(0xC0,2));
        assertFalse(FmTrace.tunerStatus(0xB6,2));
    }
    @Test public void capturesOnlyShortTunerStatusFrames(){
        assertTrue(FmTrace.tunerStatus(0xB4,4));
        assertTrue(FmTrace.tunerStatus(0xB0,2));
        assertFalse(FmTrace.tunerStatus(0xB6,9));
        assertFalse(FmTrace.tunerStatus(0xA0,3));
        assertFalse(FmTrace.tunerStatus(0xB4,33));
    }
}
