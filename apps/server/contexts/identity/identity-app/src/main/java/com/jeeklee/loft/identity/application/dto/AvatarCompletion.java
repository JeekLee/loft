package com.jeeklee.loft.identity.application.dto;

import java.util.Optional;
import lombok.NonNull;
import org.jspecify.annotations.Nullable;

/** In-process completion result. Only viewer data is public; tokens go exclusively into cookies. */
public record AvatarCompletion(
        @NonNull UserData user, @Nullable AuthTokens tokens) {
    public Optional<AuthTokens> tokensIfIssued() {
        return Optional.ofNullable(tokens);
    }

    @Override
    public String toString() {
        return "AvatarCompletion[REDACTED]";
    }
}
