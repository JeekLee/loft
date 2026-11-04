package com.jeeklee.loft.world.domain.model;

import com.jeeklee.loft.shared.annotation.CheckReturnValue;

/** A map {@code door} object; {@code target} names where it leads (studios open in M4). */
@CheckReturnValue
public record Door(String id, String target) {}
