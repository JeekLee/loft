package com.jeeklee.loft.upload.domain.model.upload;

import org.jspecify.annotations.Nullable;

/**
 * What the server learned from an mp3's frames: its length and, when a LAME/Xing tag says so, the encoder delay and
 * padding in samples (kept for M6's cross-browser start alignment; M5 plays through {@code <audio>} and ignores them).
 */
public record AudioFacts(
        long durationMs,
        @Nullable Integer encoderDelaySamples,
        @Nullable Integer encoderPaddingSamples) {

    public AudioFacts {
        if (durationMs < 1) {
            throw new IllegalArgumentException("durationMs must be positive");
        }
        if ((encoderDelaySamples == null) != (encoderPaddingSamples == null)) {
            throw new IllegalArgumentException("encoder delay and padding come together");
        }
    }
}
