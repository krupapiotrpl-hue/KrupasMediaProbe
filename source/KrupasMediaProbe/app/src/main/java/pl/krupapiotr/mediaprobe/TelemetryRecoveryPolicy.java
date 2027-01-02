package pl.krupapiotr.mediaprobe;

final class TelemetryRecoveryPolicy {
    static final long INITIAL_MS=10000L, RETRY_MS=60000L, RECONNECT_MS=120000L;
    private TelemetryRecoveryPolicy(){}
    static boolean keepDisplayOnly(boolean hasWrite,boolean hasTelemetry){
        return hasWrite && !hasTelemetry;
    }
    static boolean due(long now,long deadline,boolean ready,boolean hasTelemetry,boolean writing,
                       boolean reading,boolean discovering,boolean queueEmpty){
        return ready && !hasTelemetry && !writing && !reading && !discovering && queueEmpty && now>=deadline;
    }
}
