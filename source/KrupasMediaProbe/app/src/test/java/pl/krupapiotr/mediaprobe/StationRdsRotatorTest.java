package pl.krupapiotr.mediaprobe;

import org.junit.Test;
import static org.junit.Assert.*;

public class StationRdsRotatorTest {
    @Test public void startsWithRdsAndUsesHalfOfCycle() {
        StationRdsRotator r = new StationRdsRotator();
        assertEquals("RDS", r.select(100000L,"102.5","STACJA","RDS"));
        assertEquals("RDS", r.select(109999L,"102.5","STACJA","RDS"));
        assertEquals("STACJA", r.select(110000L,"102.5","STACJA","RDS"));
        assertEquals("STACJA", r.select(119999L,"102.5","STACJA","RDS"));
        assertEquals("RDS", r.select(120000L,"102.5","STACJA","RDS"));
    }

    @Test public void holdsRdsThroughEmptySamplesAndUpdatesWithoutRestartingCycle() {
        StationRdsRotator r = new StationRdsRotator();
        assertEquals("RDS", r.select(0L,"102.5","STACJA","RDS"));
        assertEquals("RDS", r.select(1000L,"102.5","STACJA",""));
        assertEquals("STACJA", r.select(35000L,"102.5","STACJA",null));
        assertEquals("RDS", r.select(40000L,"102.5","STACJA",""));
        assertEquals("NOWY", r.select(41000L,"102.5","STACJA","NOWY"));
        assertEquals("STACJA", r.select(55000L,"102.5","STACJA","NOWY"));
        assertEquals("NOWY", r.select(60000L,"102.5","STACJA",""));
    }

    @Test public void clearsOldRdsWhenStationOrSourceChanges() {
        StationRdsRotator r = new StationRdsRotator();
        assertEquals("RDS 1", r.select(100000L,"radio|100.0","STACJA 1","RDS 1"));
        assertEquals("STACJA 2", r.select(101000L,"radio|101.0","STACJA 2",""));
        assertEquals("RDS 2", r.select(102000L,"radio|101.0","STACJA 2","RDS 2"));
        assertEquals("STACJA 3", r.select(103000L,"radio|101.0","STACJA 3",""));
        assertEquals("RDS 3", r.select(104000L,"radio|101.0","STACJA 3","RDS 3"));
        assertEquals("STACJA 3", r.select(105000L,"other|101.0","STACJA 3",""));
        r.reset();
        assertEquals("STACJA 3", r.select(106000L,"other|101.0","STACJA 3",""));
    }

    @Test public void expiryClearsRdsButKeepsStationAndRestartsRotation() {
        StationRdsRotator r = new StationRdsRotator();
        assertEquals("RDS", r.select(1000L,"radio|100.0","STACJA","RDS"));
        r.expireRds();
        assertEquals("STACJA", r.select(122000L,"radio|100.0","STACJA",""));
        assertEquals("NOWY", r.select(123000L,"radio|100.0","STACJA","NOWY"));
        assertEquals("STACJA", r.select(133000L,"radio|100.0","STACJA",""));
    }

    @Test public void showsOnlyAvailableTextWithoutDuplicates() {
        StationRdsRotator r = new StationRdsRotator();
        assertEquals("SAM RDS", r.select(100000L,"98.4","","SAM RDS"));
        assertEquals("SAM RDS", r.select(120000L,"98.4","",""));
        assertEquals("STACJA", r.select(121000L,"99.0","STACJA","STACJA"));
        assertEquals("STACJA", r.select(122000L,"99.0","STACJA",""));
        assertEquals("", r.select(123000L,"100.0","",""));
    }
}
