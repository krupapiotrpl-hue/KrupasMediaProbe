package pl.krupapiotr.mediaprobe;
import org.junit.Test;
import static org.junit.Assert.*;
public class VoiceOverlayPolicyTest {
    @Test public void hfpWinsOverLingeringGpt(){
        assertTrue(VoiceOverlayPolicy.phoneEvidence(false,false,true,false,false,true,false));
    }
    @Test public void phoneNotificationWinsOverGpt(){
        assertTrue(VoiceOverlayPolicy.phoneEvidence(false,false,false,true,false,true,false));
    }
    @Test public void actualCallModeWinsOverGpt(){
        assertTrue(VoiceOverlayPolicy.phoneEvidence(false,false,false,false,true,true,true));
    }
    @Test public void gptAudioAloneIsNotPhone(){
        assertFalse(VoiceOverlayPolicy.phoneEvidence(false,false,false,false,true,true,false));
    }
    @Test public void noSignalIsNotPhone(){
        assertFalse(VoiceOverlayPolicy.phoneEvidence(false,false,false,false,false,false,false));
    }
    @Test public void audioFallbackStillWorks(){
        assertTrue(VoiceOverlayPolicy.phoneEvidence(false,false,false,false,true,false,false));
    }

    @Test public void explicitOemEndWithNoIndependentActiveCallIsAccepted(){
        assertEquals(12000L, VoiceOverlayPolicy.uiEndEvidence(12000L, false, false, false));
    }
    @Test public void explicitEndClosesOverlayWhileGenericAudioRemainsActive(){
        CallStatusTracker tracker = new CallStatusTracker();
        assertTrue(tracker.update(1000L, true, 0L));
        long end = VoiceOverlayPolicy.uiEndEvidence(2000L, false, false, false);
        assertFalse(tracker.update(2000L, true, end, true, false));
        assertFalse(tracker.update(2500L, true, end, true, false));
    }
    @Test public void realPhoneEvidenceStillTakesPrecedenceOverUiEnd(){
        assertEquals(0L, VoiceOverlayPolicy.uiEndEvidence(
                12000L, true, false, false));
        assertEquals(0L, VoiceOverlayPolicy.uiEndEvidence(
                12000L, false, true, false));
        assertEquals(0L, VoiceOverlayPolicy.uiEndEvidence(
                12000L, false, false, true));
    }
}
