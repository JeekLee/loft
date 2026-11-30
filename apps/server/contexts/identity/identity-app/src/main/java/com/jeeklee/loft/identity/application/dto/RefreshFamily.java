package com.jeeklee.loft.identity.application.dto;

import java.time.Instant;

/** No bearer material: Redis stores a digest, never the refresh token. */
public record RefreshFamily(
        @lombok.NonNull String id,
        @lombok.NonNull String userId,
        long authVersion,
        @lombok.NonNull Instant createdAt,
        @lombok.NonNull Instant absoluteExpiresAt,
        long generation,
        @lombok.NonNull String digest) {}
