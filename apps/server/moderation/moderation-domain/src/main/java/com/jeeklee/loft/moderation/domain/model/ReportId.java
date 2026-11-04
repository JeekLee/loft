package com.jeeklee.loft.moderation.domain.model;

import java.util.Locale;
import java.util.UUID;

/** Identity of a {@link Report}: a UUID v7 (time-ordered) in lowercase canonical form; a string in JSON. */
public record ReportId(String value) {

    public ReportId {
        String canonical;
        try {
            canonical = UUID.fromString(value).toString();
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("ReportId must be a UUID", e);
        }
        if (!canonical.equals(value.toLowerCase(Locale.ROOT))) {
            throw new IllegalArgumentException("ReportId must be a UUID in canonical form");
        }
        value = canonical;
    }

    public static ReportId of(UUID uuid) {
        return new ReportId(uuid.toString());
    }

    public UUID uuid() {
        return UUID.fromString(value);
    }

    @Override
    public String toString() {
        return value;
    }
}
