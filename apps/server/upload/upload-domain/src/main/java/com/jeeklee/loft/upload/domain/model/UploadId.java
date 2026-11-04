package com.jeeklee.loft.upload.domain.model;

import java.util.Locale;
import java.util.UUID;

/** Identity of an {@link Upload}: a UUID v7 (time-ordered) in lowercase canonical form; a string in JSON. */
public record UploadId(String value) {

    public UploadId {
        String canonical;
        try {
            canonical = UUID.fromString(value).toString();
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("UploadId must be a UUID", e);
        }
        if (!canonical.equals(value.toLowerCase(Locale.ROOT))) {
            throw new IllegalArgumentException("UploadId must be a UUID in canonical form");
        }
        value = canonical;
    }

    public static UploadId of(UUID uuid) {
        return new UploadId(uuid.toString());
    }

    public UUID uuid() {
        return UUID.fromString(value);
    }

    @Override
    public String toString() {
        return value;
    }
}
