package com.jeeklee.loft.track.domain.model.track;

import com.jeeklee.loft.shared.id.Uuids;
import java.util.UUID;
import lombok.NonNull;

/** Identity of a {@link Track}: a lowercase canonical UUID; uploads retain their time-ordered UUID v7 ids. */
public record TrackId(@NonNull String value) {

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
