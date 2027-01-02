package pl.krupapiotr.mediaprobe;

import org.junit.Test;
import static org.junit.Assert.*;

public class AudioHoldTest {
    @Test public void loggedK706CallSurvivesHiddenUiWithGptActive() {
        CallStatusTracker call = new CallStatusTracker();
        assertTrue(call.update(1000, true, 0, true, true));
        for (long now = 2000; now < 46000; now += 1000) {
            assertTrue(call.update(now, false, 0, true, true));
        }
        assertEquals(1000, call.lastEvidenceAt());
        assertFalse(call.update(46000, false, 0, true, true));
        assertFalse(call.update(47000, false, 0, true, true));
    }

    @Test public void gptAudioAloneCannotStartAnOverlay() {
        CallStatusTracker call = new CallStatusTracker();
        for (long now = 1000; now < 65000; now += 1000) {
            boolean confirmed = VoiceOverlayPolicy.phoneEvidence(false, false,
                    false, false, true, true, false);
            assertFalse(call.update(now, confirmed, 0, true, true));
        }
    }

    @Test public void hangupBeatsResidualSharedAudioAndAllowsNextCall() {
        CallStatusTracker call = new CallStatusTracker();
        assertTrue(call.update(1000, true, 0, true, true));
        assertTrue(call.update(12000, false, 0, true, true));
        assertFalse(call.update(13000, false, 13000, true, true));
        assertTrue(call.reason().contains("ROZLACZENIE"));
        assertFalse(call.update(14000, false, 13000, true, true));
        assertTrue(call.update(15000, true, 13000, true, true));
        assertTrue(call.update(26000, false, 13000, true, true));
    }

    @Test public void phoneAudioKeepsPriorBehaviorWithoutGpt() {
        CallStatusTracker call = new CallStatusTracker();
        assertTrue(call.update(1000, true, 0, true, false));
        for (long now = 2000; now <= 61000; now += 1000) {
            assertTrue(call.update(now, false, 0, true, false));
        }
        assertTrue(call.update(68999, false, 0, false, false));
        assertTrue(call.update(69000, false, 0, false, false));
        assertTrue(call.update(105999, false, 0, false, false));
        assertFalse(call.update(106000, false, 0, false, false));
    }

    @Test public void lossOfSharedAudioRestoresShortGrace() {
        CallStatusTracker call = new CallStatusTracker();
        assertTrue(call.update(1000, true, 0, true, true));
        assertTrue(call.update(10000, false, 0, true, true));
        assertFalse(call.update(11000, false, 0, false, true));
    }
}
