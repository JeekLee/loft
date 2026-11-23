package com.jeeklee.loft.world.domain.model;

import com.jeeklee.loft.shared.annotation.CheckReturnValue;

@CheckReturnValue
public record StudioNeon(String studioId, NeonSign sign) {}
