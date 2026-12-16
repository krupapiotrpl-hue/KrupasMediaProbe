package pl.krupapiotr.mediaprobe;

/** Only current OEM radio screen labels can replace a station after retuning. */
final class OemFmPolicy {
    static String station(String observed, String previous, String blocked, boolean changed) {
        String label = observed == null ? "" : observed.trim();
        if (!label.isEmpty() && !blocked.isEmpty() && SourceRouter.sameRadioLabel(label, blocked))
            return "";
        if (!label.isEmpty()) return label;
        return changed || !blocked.isEmpty() ? "" : previous;
    }
}
