package com.jeeklee.loft.world.domain.model.presence;

import com.jeeklee.loft.world.domain.model.common.Facing;
import com.jeeklee.loft.world.domain.model.common.ParticipantId;
import com.jeeklee.loft.world.domain.model.common.WorldPoint;

import com.jeeklee.loft.shared.annotation.CheckReturnValue;

/** One person's latest accepted position inside a positions batch. */
@CheckReturnValue
public record PositionUpdate(ParticipantId userId, WorldPoint position, Facing facing, boolean moving) {}
