package com.jeeklee.loft.playback.infrastructure.soundcloud;

/** Retains upstream failure type and frames, never its response/URL-bearing message or cause chain. */
final class SanitizedUpstreamFailure extends RuntimeException {
    SanitizedUpstreamFailure(Throwable original) {
        super(original.getClass().getName(), null, false, true);
        setStackTrace(original.getStackTrace());
    }
}
