package com.jeeklee.loft.world.domain.model.floor;

import com.jeeklee.loft.shared.annotation.CheckReturnValue;

/** A tile of a floor's collision grid (0-based column and row). */
@CheckReturnValue
public record Cell(int column, int row) {}
