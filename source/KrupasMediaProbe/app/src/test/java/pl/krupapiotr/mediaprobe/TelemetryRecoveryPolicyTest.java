package pl.krupapiotr.mediaprobe;
import org.junit.Test;
import static org.junit.Assert.*;

public class TelemetryRecoveryPolicyTest {
    @Test public void preserveWorkingDisplayWithoutOptionalRead(){
        assertTrue(TelemetryRecoveryPolicy.keepDisplayOnly(true,false));
        assertFalse(TelemetryRecoveryPolicy.keepDisplayOnly(true,true));
        assertFalse(TelemetryRecoveryPolicy.keepDisplayOnly(false,false));
    }
    @Test public void onlyMissingIdleLinkAfterDeadline(){
        assertFalse(TelemetryRecoveryPolicy.due(9,10,true,false,false,false,false,true));
        assertTrue(TelemetryRecoveryPolicy.due(10,10,true,false,false,false,false,true));
        assertFalse(TelemetryRecoveryPolicy.due(10,10,true,true,false,false,false,true));
        assertFalse(TelemetryRecoveryPolicy.due(10,10,false,false,false,false,false,true));
    }
    @Test public void neverInterruptGattOrQueuedWrites(){
        assertFalse(TelemetryRecoveryPolicy.due(10,10,true,false,true,false,false,true));
        assertFalse(TelemetryRecoveryPolicy.due(10,10,true,false,false,true,false,true));
        assertFalse(TelemetryRecoveryPolicy.due(10,10,true,false,false,false,true,true));
        assertFalse(TelemetryRecoveryPolicy.due(10,10,true,false,false,false,false,false));
        assertTrue(TelemetryRecoveryPolicy.RETRY_MS>=30000L);
        assertTrue(TelemetryRecoveryPolicy.RECONNECT_MS>=TelemetryRecoveryPolicy.RETRY_MS);
    }
}
