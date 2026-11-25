package com.jeeklee.loft.world.domain.model.hearing;

import com.jeeklee.loft.shared.annotation.CheckReturnValue;
import com.jeeklee.loft.world.domain.model.common.ParticipantId;
import com.jeeklee.loft.world.domain.model.common.WorldPoint;
import lombok.NonNull;
import org.jspecify.annotations.Nullable;

/**
 * One person on a floor as the hearing rule sees them: who, where their feet are, and the room (studio) they are
 * in, {@code null} in the open. The room is the studio id as a plain string; the world application's {@code RoomId}
 * maps onto it.
 */
@CheckReturnValue
public record Hearer(
        @NonNull ParticipantId id,
        @NonNull WorldPoint position,
        @Nullable String room) {}
