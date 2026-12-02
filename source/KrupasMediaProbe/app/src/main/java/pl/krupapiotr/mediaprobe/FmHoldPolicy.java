package pl.krupapiotr.mediaprobe;

/** Bounded grace for FM without a background session; explicit source changes win. */
final class FmHoldPolicy {
    static final long GRACE_MS = 120000L;
    private long lastConfirmed = -1L;
    boolean update(long now, boolean live, boolean stopped, boolean otherSource) {
        if (stopped || otherSource) { lastConfirmed = -1L; return false; }
        if (live) { lastConfirmed = now; return false; }
        if (lastConfirmed < 0 || now < lastConfirmed || now - lastConfirmed > GRACE_MS) {
            lastConfirmed = -1L;
            return false;
        }
        return true;
    }
}
