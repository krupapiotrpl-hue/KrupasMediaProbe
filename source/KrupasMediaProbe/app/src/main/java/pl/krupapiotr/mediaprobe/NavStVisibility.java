package pl.krupapiotr.mediaprobe;

import java.util.Locale;

/** NavRadio UI experiment: ST is lit/visible in stereo, extinguished in mono.
 * Never treat an arbitrary missing label or incomplete screen as mono.
 * Requires prior visible ST on the same control layout and stable samples.
 */
final class NavStVisibility {
    private String learnedPkg="", learnedLayout="", candidatePkg="", candidateFreq="";
    private long learnedAt=-1, absentSince=-1;
    static String label(CharSequence raw) {
        if (raw==null) return "";
        String s=raw.toString().trim().toUpperCase(Locale.ROOT);
        return s.equals("STEREO")?"ST":s;
    }
    static boolean anchor(String s) { return s.matches("AF|TA|TP|LOC|DX|PTY"); }
    void reset() { learnedPkg=""; learnedLayout=""; learnedAt=-1; candidatePkg=""; candidateFreq=""; absentSince=-1; }
    String observe(long now,String pkg,String freq,boolean full,String layout,boolean anchors,
            boolean visibleST,String explicitMode) {
        if (freq.isEmpty()) { absentSince=-1; return ""; }
        // Positive visible evidence may survive a bounded tree scan. Absence never does.
        if (!pkg.equals(candidatePkg) || !freq.equals(candidateFreq)) {
            candidatePkg=pkg; candidateFreq=freq; absentSince=-1;
        }
        if ("MONO".equals(explicitMode) && visibleST) { absentSince=-1; return ""; }
        if ("MONO".equals(explicitMode)) { absentSince=-1; return "MONO"; }
        if (visibleST || "STEREO".equals(explicitMode)) {
            absentSince=-1;
            if (full && anchors && visibleST) {
                learnedPkg=pkg; learnedLayout=layout; learnedAt=now;
            }
            return "STEREO";
        }
        if (!full || !anchors || !pkg.equals(learnedPkg) || !layout.equals(learnedLayout)
                || learnedAt<0 || now<learnedAt || now-learnedAt>120000L) {
            absentSince=-1; return "";
        }
        if (absentSince<0 || now<absentSince) absentSince=now;
        return now-absentSince>=1500L?"MONO":"";
    }
}
