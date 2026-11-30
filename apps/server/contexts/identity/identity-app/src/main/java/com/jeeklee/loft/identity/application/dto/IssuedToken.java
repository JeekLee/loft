package com.jeeklee.loft.identity.application.dto;

import java.time.Instant;

public record IssuedToken(
        @lombok.NonNull String value, @lombok.NonNull Instant expiresAt) {
    @Override
    public String toString() {
        return "IssuedToken[REDACTED]";
    }
}
