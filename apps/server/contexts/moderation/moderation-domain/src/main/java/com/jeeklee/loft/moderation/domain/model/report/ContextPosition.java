package com.jeeklee.loft.moderation.domain.model.report;

import com.jeeklee.loft.shared.annotation.CheckReturnValue;

/** A foot position on a floor in world pixels, as captured with a report. */
@CheckReturnValue
public record ContextPosition(double x, double y) {}
