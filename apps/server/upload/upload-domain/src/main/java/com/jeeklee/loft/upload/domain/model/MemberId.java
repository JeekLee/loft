package com.jeeklee.loft.upload.domain.model;

import java.util.Locale;
import java.util.UUID;

/**
 * A Loft user as upload sees one (the owner of uploads): identity's {@code UserId} value, a UUID in lowercase canonical
 * form, held as upload's own type (no identity dependency in the domain).
 */
public record MemberId(String value) {

    public MemberId {
        String canonical;
        try {
            canonical = UUID.fromString(value).toString();
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("MemberId must be a UUID", e);
        }
        if (!canonical.equals(value.toLowerCase(Locale.ROOT))) {
            throw new IllegalArgumentException("MemberId must be a UUID in canonical form");
        }
        value = canonical;
    }

    public static MemberId of(UUID uuid) {
        return new MemberId(uuid.toString());
    }

    public UUID uuid() {
        return UUID.fromString(value);
    }

    @Override
    public String toString() {
        return value;
    }
}
