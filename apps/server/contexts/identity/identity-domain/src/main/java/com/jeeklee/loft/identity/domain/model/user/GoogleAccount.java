package com.jeeklee.loft.identity.domain.model.user;

import lombok.NonNull;

/** What Google's OIDC login tells us about a person: stable subject, current email and its verified flag. */
public record GoogleAccount(
        @NonNull String subject, @NonNull String email, boolean emailVerified) {

    public GoogleAccount {
        if (subject.isBlank()) {
            throw new IllegalArgumentException("Google subject is blank");
        }
        if (email.isBlank()) {
            throw new IllegalArgumentException("Google email is blank");
        }
    }
}
