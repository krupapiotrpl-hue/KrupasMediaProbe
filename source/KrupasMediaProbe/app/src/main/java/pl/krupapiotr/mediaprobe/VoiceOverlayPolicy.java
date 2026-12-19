package pl.krupapiotr.mediaprobe;

/** Phone/GPT source selection does not depend on radio metadata or its age. */
final class VoiceOverlayPolicy {
    private VoiceOverlayPolicy() {}
    static boolean phoneEvidence(boolean local, boolean ui, boolean hfp, boolean notification,
                                 boolean audio, boolean gpt, boolean phoneWindow, boolean inCall) {
        if(local || ui || hfp || notification || inCall) return true;
        return audio && (!gpt || phoneWindow);
    }
}
