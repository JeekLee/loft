package com.jeeklee.loft.world.domain.model.common;

import com.jeeklee.loft.shared.annotation.CheckReturnValue;
import com.jeeklee.loft.shared.id.Uuids;
import lombok.NonNull;

/**
 * Who a presence belongs to, in the world's own terms: the string form of identity's {@code UserId} (a canonical
 * lowercase UUID; the wire's {@code user_id}). The world module may not depend on identity (ADR-0011), so the
 * realtime adapter converts {@code UserId <-> ParticipantId} by value.
 */
@CheckReturnValue
public record ParticipantId(@NonNull String value) {

    public ParticipantId {
        value = Uuids.canonical(value, "ParticipantId");
    }

    @Override
    public String toString() {
        return value;
    }
}
