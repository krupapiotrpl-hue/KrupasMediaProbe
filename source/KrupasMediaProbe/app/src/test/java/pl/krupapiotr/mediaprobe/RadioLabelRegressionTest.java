package pl.krupapiotr.mediaprobe;
import org.junit.Test;
import static org.junit.Assert.*;
public class RadioLabelRegressionTest {
    @Test public void navRadioScreenUsesStationAndRdsNotFrequencyUnit() {
        String[] screen = {"FM","103.60","MHz","TRYB","PROGRAMY","EQUALIZER","USTAWIENIA",
                "RadioESKA","> ESKA <","ST","LOC","TA","AF"};
        java.util.List<String> labels = new java.util.ArrayList<>();
        for (String item : screen) if (SourceRouter.validStation(item)) labels.add(item);
        assertEquals(java.util.Arrays.asList("RadioESKA","> ESKA <"), labels);
        assertTrue(SourceRouter.validStation(">>SK<<"));
        assertEquals(">>SK<<", SourceRouter.cleanRds(">>SK<<"));
        assertFalse(SourceRouter.sameRadioLabel("RadioESKA","> ESKA <"));
        assertFalse(SourceRouter.validStation("MHz"));
        assertFalse(SourceRouter.validStation("Radio FM"));
        assertEquals("RadioESKA", SourceRouter.radioDisplay("RadioESKA","Radio FM","MHz","FM"));
    }
    @Test public void repeatedEmptySeparatorsAreRemoved() {
        assertEquals("VoxFM", SourceRouter.cleanRds("VoxFM - -"));
        assertTrue(SourceRouter.sameRadioLabel("VoxFM - -", "VOX FM"));
        assertFalse(SourceRouter.sameRadioLabel("VoxFM", "Artist - Song"));
        assertFalse(SourceRouter.sameRadioLabel("", ""));
    }
}