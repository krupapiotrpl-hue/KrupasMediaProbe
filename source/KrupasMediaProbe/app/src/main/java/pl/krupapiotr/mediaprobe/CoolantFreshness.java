package pl.krupapiotr.mediaprobe;

/** A missing, stale or invalid coolant reading must never masquerade as fresh. */
final class CoolantFreshness {
    private CoolantFreshness() {}
    static String display(int quality, long ageMs, String raw) {
        if (quality != 1 || ageMs < 0 || ageMs > 5000L ||
                raw == null || !raw.matches("-?[0-9]{1,3}")) return "-- °C";
        return raw + " °C";
    }
}
