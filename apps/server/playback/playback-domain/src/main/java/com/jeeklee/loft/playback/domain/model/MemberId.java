package com.jeeklee.loft.playback.domain.model;

import java.util.Locale;
import java.util.UUID;

/** A Loft user as playback sees one (adder, listener, admin): identity's {@code UserId} value. Playback never imports identity's types (ADR-0011); adapters convert by value. A UUID in lowercase canonical form; a string in JSON. */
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
