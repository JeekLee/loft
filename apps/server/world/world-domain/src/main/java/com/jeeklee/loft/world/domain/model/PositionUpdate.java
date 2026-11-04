package com.jeeklee.loft.world.domain.model;

import com.jeeklee.loft.shared.annotation.CheckReturnValue;

/** One person's latest accepted position inside a positions batch. */
@CheckReturnValue
public record PositionUpdate(ParticipantId userId, WorldPoint position, Facing facing, boolean moving) {}
