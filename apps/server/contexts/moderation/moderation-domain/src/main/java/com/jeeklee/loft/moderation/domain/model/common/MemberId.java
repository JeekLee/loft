package com.jeeklee.loft.moderation.domain.model.common;

import com.jeeklee.loft.shared.id.Uuids;
import java.util.UUID;

/**
 * A user as moderation sees them: the identity {@code UserId} value (a UUID, lowercase canonical form; a string in
 * JSON). Moderation never holds identity's type; the identity adapter converts at the boundary.
 */
public record MemberId(String value) {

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
