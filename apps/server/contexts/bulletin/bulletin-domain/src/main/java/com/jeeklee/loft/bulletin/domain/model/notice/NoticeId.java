package com.jeeklee.loft.bulletin.domain.model.notice;

import com.jeeklee.loft.shared.id.Uuids;
import java.util.UUID;
import lombok.NonNull;

/** Identity of a {@link Notice}: a UUID v7 (time-ordered) in lowercase canonical form; a string in JSON. */
public record NoticeId(@NonNull String value) {

    public NoticeId {
        value = Uuids.canonical(value, "NoticeId");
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
