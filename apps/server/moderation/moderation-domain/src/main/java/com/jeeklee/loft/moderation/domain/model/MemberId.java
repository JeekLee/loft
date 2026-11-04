package com.jeeklee.loft.moderation.domain.model;

import java.util.Locale;
import java.util.UUID;

/**
 * A user as moderation sees them: the identity {@code UserId} value (a UUID, lowercase canonical form; a string in
 * JSON). Moderation never holds identity's type; the identity adapter converts at the boundary.
 */
public record MemberId(String value) {

    public MemberId {
        String canonical;
        try {
            canonical = UUID.fromString(value).toString();
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("MemberId must be a UUID", e);
        }
        // UUID.fromString also accepts short groups; only the canonical spelling is an id.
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
