package pl.krupapiotr.mediaprobe;
import org.junit.Test;
import static org.junit.Assert.*;
public class BleRecoveryPolicyTest {
 @Test public void cachedFailureFallsBackToFilteredThenBroad(){
  assertTrue(BleRecoveryPolicy.useCached(0,true));
  assertFalse(BleRecoveryPolicy.useCached(1,true));
  assertFalse(BleRecoveryPolicy.broadScan(1,0,true));
  assertTrue(BleRecoveryPolicy.broadScan(2,1,true));
  assertTrue(BleRecoveryPolicy.useCached(3,true));
 }
 @Test public void unknownPeerNeverUsesCache(){
  for(int i=0;i<9;i++)assertFalse(BleRecoveryPolicy.useCached(i,false));
  assertFalse(BleRecoveryPolicy.broadScan(0,0,false));
  assertTrue(BleRecoveryPolicy.broadScan(1,1,false));
 }
}
