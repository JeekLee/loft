package com.jeeklee.loft.playback.domain.model.common;

import com.jeeklee.loft.shared.id.Uuids;
import java.util.UUID;
import lombok.NonNull;

/** An uploaded mp3 as playback refers to it: the upload BC's id value (no foreign key across BCs). A UUID in lowercase canonical form; a string in JSON. */
public record UploadId(@NonNull String value) {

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
