package pl.krupapiotr.mediaprobe;

/** A visible, previously confirmed floating call panel can renew a call, but
 * cannot start one. Uses elapsed realtime, and never saves window IDs to disk. */
final class CallWindowLease {
    static final CallWindowLease INSTANCE = new CallWindowLease();
    private String bound = "";
    private long observed = -1;
    private static final long FRESH_MS = 6500;
    void beginScan() { observed = -1; }
    void observe(long now, String id, boolean confirmed, boolean floating) {
        if(id==null || id.isEmpty())return;
        if(confirmed && floating) bound=id;
        if(floating && id.equals(bound)) observed=now;
    }
    boolean fresh(long now) {
        return !bound.isEmpty() && observed>=0 && now>=observed && now-observed<FRESH_MS;
    }
    void clear() { bound=""; observed=-1; }
}
