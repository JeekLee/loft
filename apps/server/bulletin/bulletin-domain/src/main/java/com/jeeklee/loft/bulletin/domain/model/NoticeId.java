package com.jeeklee.loft.bulletin.domain.model;

import java.util.Locale;
import java.util.UUID;

/** Identity of a {@link Notice}: a UUID v7 (time-ordered) in lowercase canonical form; a string in JSON. */
public record NoticeId(String value) {

    public NoticeId {
        String canonical;
        try {
            canonical = UUID.fromString(value).toString();
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("NoticeId must be a UUID", e);
        }
        if (!canonical.equals(value.toLowerCase(Locale.ROOT))) {
            throw new IllegalArgumentException("NoticeId must be a UUID in canonical form");
        }
        value = canonical;
    }

    public static NoticeId of(UUID uuid) {
        return new NoticeId(uuid.toString());
    }

    public UUID uuid() {
        return UUID.fromString(value);
    }

    @Override
    public String toString() {
        return value;
    }
}
