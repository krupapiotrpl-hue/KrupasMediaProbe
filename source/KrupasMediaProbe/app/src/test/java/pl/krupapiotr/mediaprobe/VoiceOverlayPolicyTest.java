package pl.krupapiotr.mediaprobe;
import org.junit.Test;
import static org.junit.Assert.*;
public class VoiceOverlayPolicyTest {
    @Test public void hfpWinsOverLingeringGpt(){
        assertTrue(VoiceOverlayPolicy.phoneEvidence(false,false,true,false,false,true,false,false));
    }
    @Test public void phoneNotificationWinsOverGpt(){
        assertTrue(VoiceOverlayPolicy.phoneEvidence(false,false,false,true,false,true,false,false));
    }
    @Test public void actualCallModeWinsOverGpt(){
        assertTrue(VoiceOverlayPolicy.phoneEvidence(false,false,false,false,true,true,false,true));
    }
    @Test public void gptAudioAloneIsNotPhone(){
        assertFalse(VoiceOverlayPolicy.phoneEvidence(false,false,false,false,true,true,false,false));
    }
    @Test public void noSignalIsNotPhone(){
        assertFalse(VoiceOverlayPolicy.phoneEvidence(false,false,false,false,false,false,false,false));
    }
    @Test public void audioFallbackStillWorks(){
        assertTrue(VoiceOverlayPolicy.phoneEvidence(false,false,false,false,true,false,false,false));
        assertTrue(VoiceOverlayPolicy.phoneEvidence(false,false,false,false,true,true,true,false));
    }
}
