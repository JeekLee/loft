package com.jeeklee.loft.upload.domain.model.upload;

import com.jeeklee.loft.shared.id.Uuids;
import java.util.UUID;

/** Identity of an {@link Upload}: a UUID v7 (time-ordered) in lowercase canonical form; a string in JSON. */
public record UploadId(String value) {

    public UploadId {
        value = Uuids.canonical(value, "UploadId");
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
