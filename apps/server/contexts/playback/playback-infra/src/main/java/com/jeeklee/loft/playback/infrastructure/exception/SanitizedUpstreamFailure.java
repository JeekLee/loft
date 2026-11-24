package com.jeeklee.loft.playback.infrastructure.exception;

/** Retains upstream failure type and frames, never its response/URL-bearing message or cause chain. */
public final class SanitizedUpstreamFailure extends RuntimeException {
    public SanitizedUpstreamFailure(Throwable original) {
        super(original.getClass().getName(), null, false, true);
        setStackTrace(original.getStackTrace());
    }
}
