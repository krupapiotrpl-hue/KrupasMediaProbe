package pl.krupapiotr.mediaprobe;

import org.junit.Test;
import static org.junit.Assert.assertEquals;

public class CoolantFreshnessTest {
    @Test public void showsFresh() {
        assertEquals("73 °C", CoolantFreshness.display(1, 1000L, "73"));
        assertEquals("-4 °C", CoolantFreshness.display(1, 0L, "-4"));
    }
    @Test public void rejectsOldAndMissing() {
        assertEquals("-- °C", CoolantFreshness.display(2, 1L, "73"));
        assertEquals("-- °C", CoolantFreshness.display(1, 5001L, "73"));
        assertEquals("-- °C", CoolantFreshness.display(0, 0L, "--"));
        assertEquals("-- °C", CoolantFreshness.display(1, -1L, "73"));
        assertEquals("-- °C", CoolantFreshness.display(1, 0L, "--"));
    }
    @Test public void recoversOnFreshSample() {
        assertEquals("-- °C", CoolantFreshness.display(2, 1L, "73"));
        assertEquals("21 °C", CoolantFreshness.display(1, 0L, "21"));
    }
}
