package com.jeeklee.loft.playback.domain.model;

import java.util.Locale;
import java.util.UUID;

/** An uploaded mp3 as playback refers to it: the upload BC's id value (no foreign key across BCs). A UUID in lowercase canonical form; a string in JSON. */
public record UploadId(String value) {

    public UploadId {
        String canonical;
        try {
            canonical = UUID.fromString(value).toString();
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("UploadId must be a UUID", e);
        }
        // UUID.fromString also accepts short groups; only the canonical spelling is an id.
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
