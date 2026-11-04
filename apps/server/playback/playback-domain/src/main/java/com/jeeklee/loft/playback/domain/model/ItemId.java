package com.jeeklee.loft.playback.domain.model;

import java.util.Locale;
import java.util.UUID;

/** Identity of a {@link QueueItem}: a UUID v7 (time-ordered). A UUID in lowercase canonical form; a string in JSON. */
public record ItemId(String value) {

    public ItemId {
        String canonical;
        try {
            canonical = UUID.fromString(value).toString();
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("ItemId must be a UUID", e);
        }
        // UUID.fromString also accepts short groups; only the canonical spelling is an id.
        if (!canonical.equals(value.toLowerCase(Locale.ROOT))) {
            throw new IllegalArgumentException("ItemId must be a UUID in canonical form");
        }
        value = canonical;
    }

    public static ItemId of(UUID uuid) {
        return new ItemId(uuid.toString());
    }

    public UUID uuid() {
        return UUID.fromString(value);
    }

    @Override
    public String toString() {
        return value;
    }
}
