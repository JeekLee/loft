package com.jeeklee.loft.track.application.dto;

import java.net.URI;
import java.time.Instant;
import lombok.NonNull;
import org.jspecify.annotations.Nullable;

/**
 * What a player needs to play an upload: short-lived read URLs. Never put into broadcasts (ruling R9):
 * playback hands it out only after checking that the caller is in the audience.
 *
 * @param expiresAt when the first of the URLs stops working
 */
public record TrackMedia(
        @NonNull URI audioUrl,
        @Nullable URI coverUrl,
        @NonNull Instant expiresAt,
        @Nullable Integer encoderDelaySamples,
        @Nullable Integer encoderPaddingSamples) {}
