package com.jeeklee.loft.world.domain.model;

import com.jeeklee.loft.shared.annotation.CheckReturnValue;
import java.util.Locale;
import java.util.UUID;

/**
 * Who a presence belongs to, in the world's own terms: the string form of identity's {@code UserId} (a canonical
 * lowercase UUID; the wire's {@code user_id}). The world module may not depend on identity (ADR-0011), so the
 * realtime adapter converts {@code UserId <-> ParticipantId} by value.
 */
@CheckReturnValue
public record ParticipantId(String value) {

    public ParticipantId {
        String canonical;
        try {
            canonical = UUID.fromString(value).toString();
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("ParticipantId must be a UUID", e);
        }
        if (!canonical.equals(value.toLowerCase(Locale.ROOT))) {
            throw new IllegalArgumentException("ParticipantId must be a UUID in canonical form");
        }
        value = canonical;
    }

    @Override
    public String toString() {
        return value;
    }
}
