package pl.krupapiotr.mediaprobe;
import org.junit.Test;
import static org.junit.Assert.*;
public class RadioLabelRegressionTest {
    @Test public void repeatedEmptySeparatorsAreRemoved() {
        assertEquals("VoxFM", SourceRouter.cleanRds("VoxFM - -"));
        assertTrue(SourceRouter.sameRadioLabel("VoxFM - -", "VOX FM"));
        assertFalse(SourceRouter.sameRadioLabel("VoxFM", "Artist - Song"));
        assertFalse(SourceRouter.sameRadioLabel("", ""));
    }
}