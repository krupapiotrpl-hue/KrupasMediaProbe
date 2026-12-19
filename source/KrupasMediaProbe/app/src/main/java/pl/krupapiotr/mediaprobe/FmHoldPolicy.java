package pl.krupapiotr.mediaprobe;

/** Keep confirmed FM until an explicit stop or another active source; GRACE_MS is for RDS freshness only. */
final class FmHoldPolicy {
    static final long GRACE_MS = 120000L;
    private long lastConfirmed = -1L;
    void reset() { lastConfirmed = -1L; }
    boolean update(long now, boolean live, boolean stopped, boolean otherSource) {
        if (stopped || otherSource) { lastConfirmed = -1L; return false; }
        if (live) { lastConfirmed = now; return false; }
        if (lastConfirmed < 0 || now < lastConfirmed) {
            lastConfirmed = -1L;
            return false;
        }
        return true;
    }
}
