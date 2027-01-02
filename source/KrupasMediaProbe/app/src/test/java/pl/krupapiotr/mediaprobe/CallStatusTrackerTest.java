package pl.krupapiotr.mediaprobe;

import org.junit.Test;
import static org.junit.Assert.*;

/** Regression tests for K706 phone overlay and missing OEM hang-up events. */
public class CallStatusTrackerTest {
    @Test public void staysIdleWithoutAnyCallEvidence() {
        CallStatusTracker c = new CallStatusTracker();
        assertFalse(c.update(1000, false, 0));
        assertFalse(c.update(120000, false, 0));
    }

    @Test public void shortLossOfBluetoothEvidenceDoesNotFlicker() {
        CallStatusTracker c = new CallStatusTracker();
        assertTrue(c.update(1000, true, 0));
        assertTrue(c.update(5000, false, 0));
        assertTrue(c.update(8999, false, 0));
        assertEquals(1000, c.lastEvidenceAt());
    }

    @Test public void staleCallClearsEvenIfNoOemHangupBroadcastArrives() {
        CallStatusTracker c = new CallStatusTracker();
        assertTrue(c.update(1000, true, 0));
        assertTrue(c.update(8999, false, 0));
        assertTrue(c.update(9000, false, 0));
        assertTrue(c.update(45999, false, 0));
        assertFalse(c.update(46000, false, 0));
        assertTrue(c.reason().contains("WYGASZONO"));
        assertFalse(c.update(800000, false, 0));
    }

    @Test public void freshSignalRestartsGracePeriod() {
        CallStatusTracker c = new CallStatusTracker();
        assertTrue(c.update(1000, true, 0));
        assertTrue(c.update(5000, false, 0));
        assertTrue(c.update(6000, true, 0));
        assertTrue(c.update(13999, false, 0));
        assertTrue(c.update(14000, false, 0));
        assertTrue(c.update(50999, false, 0));
        assertFalse(c.update(51000, false, 0));
        assertTrue(c.update(51500, true, 0));
    }

    @Test public void explicitHangupWinsOverCachedPositiveSignal() {
        CallStatusTracker c = new CallStatusTracker();
        assertTrue(c.update(1000, true, 0));
        assertFalse(c.update(6000, true, 6000));
        assertFalse(c.update(7000, true, 6000));
        assertFalse(c.update(8000, false, 6000));
        assertTrue(c.update(9000, true, 6000));
    }

    @Test public void endEventOlderThanCurrentCallIsIgnored() {
        CallStatusTracker c = new CallStatusTracker();
        assertTrue(c.update(50000, true, 10000));
        assertTrue(c.update(51000, true, 10000));
    }

    @Test public void staleHangupCannotEndNextCall() {
        CallStatusTracker c = new CallStatusTracker();
        assertTrue(c.update(1000, true, 0));
        assertFalse(c.update(2000, false, 2000));
        assertTrue(c.update(4000, true, 2000));
        assertTrue(c.update(6000, false, 2000));
    }
}
