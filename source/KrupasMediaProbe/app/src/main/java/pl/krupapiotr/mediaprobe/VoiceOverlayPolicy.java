package pl.krupapiotr.mediaprobe;

/** Phone/GPT source selection does not depend on radio metadata or its age. */
final class VoiceOverlayPolicy {
    private VoiceOverlayPolicy() {}
    static boolean phoneEvidence(boolean local, boolean ui, boolean hfp, boolean notification,
                                 boolean audio, boolean gpt, boolean inCall) {
        if(local || ui || hfp || notification || inCall) return true;
        // An open OEM Bluetooth window plus GPT voice is not a call;
        // ui above means the detector actually identified a call in the window.
        return audio && !gpt;
    }

    static long uiEndEvidence(long endedAt, boolean hfp, boolean local,
                              boolean inCall, boolean audio, boolean gpt) {
        // GPT voice can leave generic audio active after an OEM hang-up.
        // Only independent phone evidence can suppress the UI end in that case.
        return hfp || local || inCall || (audio && !gpt) ? 0L : endedAt;
    }
}
