package com.jeeklee.loft.track.domain.model.common;

import com.jeeklee.loft.shared.id.Uuids;
import java.util.UUID;
import lombok.NonNull;

/**
 * A Loft user as upload sees one (the owner of uploads): identity's {@code UserId} value, a UUID in lowercase canonical
 * form, held as upload's own type (no identity dependency in the domain).
 */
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
