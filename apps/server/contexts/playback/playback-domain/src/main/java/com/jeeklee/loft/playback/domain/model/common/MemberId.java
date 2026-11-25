package com.jeeklee.loft.playback.domain.model.common;

import com.jeeklee.loft.shared.id.Uuids;
import java.util.UUID;
import lombok.NonNull;

/** A Loft user as playback sees one (adder, listener, admin): identity's {@code UserId} value. Playback never imports identity's types (ADR-0011); adapters convert by value. A UUID in lowercase canonical form; a string in JSON. */
public record MemberId(@NonNull String value) {

    public MemberId {
        value = Uuids.canonical(value, "MemberId");
    }

    public static MemberId of(UUID uuid) {
        return new MemberId(uuid.toString());
    }

    public UUID uuid() {
        return UUID.fromString(value);
    }

    @Override
    public String toString() {
        return value;
    }
}
