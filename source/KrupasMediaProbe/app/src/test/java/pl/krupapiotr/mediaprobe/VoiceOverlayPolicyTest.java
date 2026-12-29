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

    @Test public void oemEndIsNotMaskedByGptAudio(){
        assertEquals(12000L, VoiceOverlayPolicy.uiEndEvidence(
                12000L, false, false, false, true, true));
    }
    @Test public void realPhoneEvidenceStillTakesPrecedenceOverUiEnd(){
        assertEquals(0L, VoiceOverlayPolicy.uiEndEvidence(
                12000L, true, false, false, true, true));
        assertEquals(0L, VoiceOverlayPolicy.uiEndEvidence(
                12000L, false, true, false, true, true));
        assertEquals(0L, VoiceOverlayPolicy.uiEndEvidence(
                12000L, false, false, true, true, true));
    }
}
