package pl.krupapiotr.mediaprobe;
final class BleRecoveryPolicy {
    private BleRecoveryPolicy(){}
    // cached -> filtered -> broad; without cache, alternate both scans.
    static boolean useCached(int failures, boolean validAddress){return validAddress && failures%3==0;}
    static boolean broadScan(int failures,int scanFailures,boolean validAddress){
        return validAddress ? failures%3==2 : (scanFailures&1)!=0 || (scanFailures==0 && (failures&1)!=0);
    }
}
