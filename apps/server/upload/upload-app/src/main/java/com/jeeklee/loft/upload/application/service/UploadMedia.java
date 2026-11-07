package com.jeeklee.loft.upload.application.service;

import java.net.URI;
import java.time.Instant;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/**
 * What a player needs to play an upload: short-lived read URLs. Never put into broadcasts (ruling R9):
 * playback hands it out only after checking that the caller is in the audience.
 *
 * @param expiresAt when the first of the URLs stops working
 */
public record UploadMedia(
        URI audioUrl,
        Optional<URI> coverUrl,
        Instant expiresAt,
        @Nullable Integer encoderDelaySamples,
        @Nullable Integer encoderPaddingSamples) {}
