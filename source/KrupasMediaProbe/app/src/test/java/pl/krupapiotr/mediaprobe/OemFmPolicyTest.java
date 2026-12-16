package pl.krupapiotr.mediaprobe;

import org.junit.Test;
import static org.junit.Assert.*;

public class OemFmPolicyTest {
    @Test public void oldStationBlockedAfterTune() {
        assertEquals("", OemFmPolicy.station("Radio Lublin", "Radio Lublin", "Radio Lublin", true));
        assertEquals("", OemFmPolicy.station("Radio Lublin", "", "Radio Lublin", false));
        assertEquals("RMF Classic", OemFmPolicy.station("RMF Classic", "", "Radio Lublin", false));
    }
    @Test public void missingSamplesDoNotClearConfirmedStation() {
        assertEquals("RMF Classic", OemFmPolicy.station("", "RMF Classic", "", false));
        assertEquals("", OemFmPolicy.station("", "RMF Classic", "", true));
    }
    @Test public void navRadioIsSeparate() {
        assertTrue(SourceRouter.isNavRadioPackage("com.navimod.navradio"));
        assertFalse(SourceRouter.isNavRadioPackage("com.qf.radio"));
    }
}
