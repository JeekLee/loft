package com.jeeklee.loft.playback.domain.model.channel;

import com.jeeklee.loft.shared.id.Uuids;
import java.util.UUID;
import lombok.NonNull;

/** Identity of a {@link QueueItem}: a UUID v7 (time-ordered). A UUID in lowercase canonical form; a string in JSON. */
public record ItemId(@NonNull String value) {

    public ItemId {
        value = Uuids.canonical(value, "ItemId");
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
