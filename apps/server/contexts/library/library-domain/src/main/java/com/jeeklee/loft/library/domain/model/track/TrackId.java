package com.jeeklee.loft.library.domain.model.track;

import com.jeeklee.loft.shared.id.Uuids;
import java.util.UUID;

/** Identity of an {@link Track}: a UUID v7 (time-ordered) in lowercase canonical form; a string in JSON. */
public record TrackId(String value) {

    public TrackId {
        value = Uuids.canonical(value, "UploadId");
    }

    public static TrackId of(UUID uuid) {
        return new TrackId(uuid.toString());
    }

    public UUID uuid() {
        return UUID.fromString(value);
    }

    @Override
    public String toString() {
        return value;
    }
}
