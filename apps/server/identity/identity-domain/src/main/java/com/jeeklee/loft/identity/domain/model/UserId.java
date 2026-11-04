package com.jeeklee.loft.identity.domain.model;

import java.util.Locale;
import java.util.UUID;

/** Identity of a {@link User}: a UUID (v7 for new users) in lowercase canonical form; a string in JSON. */
public record UserId(String value) {

    public UserId {
        // Rejects anything that is not a UUID; UUID.fromString also accepts short groups, so compare round-trip.
        String canonical;
        try {
            canonical = UUID.fromString(value).toString();
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("UserId must be a UUID", e);
        }
        if (!canonical.equals(value.toLowerCase(Locale.ROOT))) {
            throw new IllegalArgumentException("UserId must be a UUID in canonical form");
        }
        value = canonical;
    }

    @Override
    public String toString() {
        return value;
    }
}
