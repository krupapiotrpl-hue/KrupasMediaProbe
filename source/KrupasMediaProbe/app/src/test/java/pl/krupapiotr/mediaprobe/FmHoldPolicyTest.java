package pl.krupapiotr.mediaprobe;

import org.junit.Test;
import static org.junit.Assert.*;

public class FmHoldPolicyTest {
    @Test public void holdsThroughMissingSamplesWithoutTimeout() {
        FmHoldPolicy p = new FmHoldPolicy();
        assertFalse(p.update(1000L, false, false, false));
        assertFalse(p.update(2000L, true, false, false));
        assertTrue(p.update(27001L, false, false, false));
        assertTrue(p.update(122000L, false, false, false));
        assertTrue(p.update(122001L, false, false, false));
        assertTrue(p.update(1802000L, false, false, false));
    }
    @Test public void stopAndOtherSourcesClearImmediately() {
        FmHoldPolicy p = new FmHoldPolicy();
        p.update(1000L, true, false, false);
        assertFalse(p.update(2000L, false, true, false));
        assertFalse(p.update(3000L, false, false, false));
        p.update(4000L, true, false, false);
        assertFalse(p.update(5000L, false, false, true));
        assertFalse(p.update(6000L, false, false, false));
    }
}
