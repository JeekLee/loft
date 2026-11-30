package com.jeeklee.loft.identity.application.dto;

/** In-process result only; never serialize this as a public API response. */
public record AuthTokens(
        @lombok.NonNull IssuedToken access, @lombok.NonNull IssuedToken refresh) {
    @Override
    public String toString() {
        return "AuthTokens[REDACTED]";
    }
}
