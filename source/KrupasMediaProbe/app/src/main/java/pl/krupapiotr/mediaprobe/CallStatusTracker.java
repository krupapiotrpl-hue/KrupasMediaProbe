package pl.krupapiotr.mediaprobe;

/**
 * Tracks calls from independent K706/Android signals.
 *
 * A short loss of HFP/UI/audio evidence must not flicker T|, but missing OEM
 * hang-up broadcasts must never leave T|ROZMOWA latched indefinitely.
 * All timestamps are wall-clock milliseconds, consistent with call observers.
 */
final class CallStatusTracker {
    static final long EVIDENCE_GRACE_MS = 45_000L;
    static final long GPT_NO_AUDIO_GRACE_MS = 8_000L;
    // K706 reports the same generic communication audio for a hidden OEM
    // phone call and GPT Voice. Without a fresh phone signal, never latch T|.
    static final long SHARED_AUDIO_GRACE_MS = 45_000L;

    private boolean active;
    private long began;
    private long lastEvidence;
    private boolean waitForEvidenceToDrop;
    private String reason = "BRAK POTWIERDZONEJ ROZMOWY";

    boolean update(long now, boolean confirmed, long endAt) {
        return update(now, confirmed, endAt, false, false);
    }

    boolean update(long now, boolean confirmed, long endAt,
                   boolean phoneAudio, boolean gptVoice) {
        return update(now,confirmed,endAt,phoneAudio,gptVoice,false);
    }

    boolean update(long now,boolean confirmed,long endAt,boolean phoneAudio,boolean gptVoice,boolean qfHold) {
        return update(now,confirmed,endAt,phoneAudio,gptVoice,qfHold,false);
    }

    boolean update(long now,boolean confirmed,long endAt,boolean phoneAudio,boolean gptVoice,
                   boolean qfHold,boolean sameWindow) {
        // End events beat cached positive UI samples for the previous call.
        if (active && endAt > began && endAt <= now) {
            active = false;
            waitForEvidenceToDrop = confirmed;
            reason = "POTWIERDZONE ROZLACZENIE";
            return false;
        }
        // An old positive event may remain cached for several seconds after
        // an explicit hang-up. It must not restart T| immediately.
        if (waitForEvidenceToDrop) {
            if (!confirmed) waitForEvidenceToDrop = false;
            reason = "ROZLACZONO - OCZEKIWANIE NA NOWY SYGNAL";
            return false;
        }
        if (confirmed) {
            if (!active) began = now;
            active = true;
            lastEvidence = now;
            reason = "ROZMOWA POTWIERDZONA";
        } else if (active) {
            final long missingMs = Math.max(0L, now - lastEvidence);
            if (sameWindow) {
                // Only an already-confirmed live phone panel may renew the lease.
                lastEvidence=now;
                reason="PODTRZYMANIE - TO SAMO OKNO ROZMOWY";
            } else if (qfHold && !gptVoice && missingMs<45000L) {
                reason="PODTRZYMANIE - OKNO QF";
            } else if (phoneAudio && !gptVoice) {
                lastEvidence = now;
                reason = "PODTRZYMANIE - AUDIO ROZMOWY";
            } else if (phoneAudio && missingMs < SHARED_AUDIO_GRACE_MS) {
                // Shared voice audio may hold an existing call, not open one,
                // or restart this deadline on every audio sample.
                reason = "PODTRZYMANIE - WSPOLNE AUDIO GPT/BT";
            } else if (missingMs >= (gptVoice ? (phoneAudio ? SHARED_AUDIO_GRACE_MS : GPT_NO_AUDIO_GRACE_MS) : EVIDENCE_GRACE_MS)) {
                active = false;
                reason = phoneAudio && gptVoice ?
                        "WYGASZONO - BRAK POTWIERDZENIA TELEFONU PRZEZ 45 S" :
                        (gptVoice ? "WYGASZONO - BRAK POTWIERDZENIA PRZEZ 8 S (GPT)" :
                        "WYGASZONO - BRAK POTWIERDZENIA PRZEZ 45 S");
            } else {
                reason = "PODTRZYMANIE - BRAK NOWEGO SYGNALU";
            }
        } else {
            reason = "BRAK POTWIERDZONEJ ROZMOWY";
        }
        return active;
    }

    String reason() { return reason; }
    long lastEvidenceAt() { return lastEvidence; }
}
