package pl.krupapiotr.mediaprobe;

import java.util.Locale;
import java.util.LinkedHashMap;
import java.util.Map;

/** UI labels are not necessarily active. '?' marks an unverified indication. */
final class FmIndicatorPolicy {
    private final Map<String,Integer> states = new LinkedHashMap<>();
    private static final String[] ORDER = {"ST","MONO","TA","TP","AF","LOC","PTY"};
    private static final long MAX_AGE_MS = 45000L;
    void observe(CharSequence raw, boolean checkable, boolean checked, boolean selected) {
        if (raw == null) return;
        String s = raw.toString().trim().toUpperCase(Locale.ROOT);
        if (s.equals("STEREO")) s = "ST";
        if (!s.matches("ST|MONO|TA|TP|AF|LOC|PTY")) return;
        int state = checkable ? (checked ? 2 : 0) : (selected ? 2 : 1);
        // Prefer an explicit checked/selected state to an unqualified label.
        Integer old = states.get(s);
        if (old == null || state == 2 || (old == 1 && state == 0)) states.put(s,state);
    }
    // A static ST label is not proof of stereo, and an unchecked label
    // is not proof of mono. Require one explicit, non-contradictory state.
    String confirmedAudioMode() {
        boolean stereo=states.getOrDefault("ST",0)==2;
        boolean mono=states.getOrDefault("MONO",0)==2;
        return stereo==mono ? "" : stereo ? "STEREO" : "MONO";
    }
    static String currentNavAudio(long now,long seen,boolean visible,
            String pkg,String freq,String statusPkg,String statusFreq,String mode) {
        // A confirmed observation can be held briefly while the same live FM station is in background.
        long maxAge=visible?5000L:120000L;
        if (!SourceRouter.isNavRadioPackage(pkg) || seen<=0 ||
                now<seen || now-seen>maxAge || freq.isEmpty() ||
                !pkg.equals(statusPkg) || !freq.equals(statusFreq)) return "";
        return "STEREO".equals(mode)||"MONO".equals(mode) ? mode : "";
    }
    static String appendAudio(String suffix,String mode,int budget) {
        if (!"STEREO".equals(mode) && !"MONO".equals(mode)) return suffix;
        // Keep complete audio mode and tuner settings; PTY is the last
        // optional token and is omitted only if the negotiated BLE budget is exceeded.
        String remaining=suffix.trim();
        while(!remaining.isEmpty() && remaining.length()+1+mode.length()>budget) {
            int last=remaining.lastIndexOf(' ');
            remaining=last<0?"":remaining.substring(0,last);
        }
        return remaining.isEmpty()?mode:remaining+" "+mode;
    }
    String text() {
        StringBuilder b = new StringBuilder();
        for (String label : ORDER) {
            int state = states.getOrDefault(label,0);
            if (state == 0) continue;
            // Do not display two contradictory audio modes.
            if (label.equals("ST") && states.getOrDefault("MONO",0) == 2) continue;
            if (label.equals("MONO") && (states.getOrDefault("ST",0) == 2 ||
                    (state == 1 && states.getOrDefault("ST",0) == 1))) continue;
            String token = label + (state == 1 ? "?" : "");
            // Fits even an unnegotiated 20-byte BLE packet, including FM:.
            if (b.length() + (b.length() == 0 ? 0 : 1) + token.length() > 17) continue;
            if (b.length() > 0) b.append(' ');
            b.append(token);
        }
        return b.toString();
    }
    static String current(long now, long seen, String pkg, String freq,
                          String statusPkg, String statusFreq, String value) {
        if (seen <= 0 || now < seen || now-seen > MAX_AGE_MS ||
                pkg.isEmpty() || freq.isEmpty() ||
                !pkg.equals(statusPkg) || !freq.equals(statusFreq)) return "";
        return value != null && value.length() <= 17 ? value : "";
    }
}
