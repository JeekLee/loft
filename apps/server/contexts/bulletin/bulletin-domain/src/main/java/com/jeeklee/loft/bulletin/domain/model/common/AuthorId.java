package com.jeeklee.loft.bulletin.domain.model.common;

import com.jeeklee.loft.shared.id.Uuids;
import java.util.UUID;
import lombok.NonNull;

/**
 * A user as bulletin sees them: the identity {@code UserId} value (a UUID, lowercase canonical form; a string in
 * JSON). Bulletin never holds identity's type; the identity adapter converts at the boundary.
 */
public record AuthorId(@NonNull String value) {

    public AuthorId {
        value = Uuids.canonical(value, "AuthorId");
    }

    public static AuthorId of(UUID uuid) {
        return new AuthorId(uuid.toString());
    }

    public UUID uuid() {
        return UUID.fromString(value);
    }

    @Override
    public String toString() {
        return value;
    }
}
