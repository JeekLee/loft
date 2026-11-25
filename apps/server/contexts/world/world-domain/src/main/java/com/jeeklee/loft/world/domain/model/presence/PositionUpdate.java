package com.jeeklee.loft.world.domain.model.presence;

import com.jeeklee.loft.shared.annotation.CheckReturnValue;
import com.jeeklee.loft.world.domain.model.common.Facing;
import com.jeeklee.loft.world.domain.model.common.ParticipantId;
import com.jeeklee.loft.world.domain.model.common.WorldPoint;
import lombok.NonNull;

/** One person's latest accepted position inside a positions batch. */
@CheckReturnValue
public record PositionUpdate(
        @NonNull ParticipantId userId,
        @NonNull WorldPoint position,
        @NonNull Facing facing,
        boolean moving) {}
