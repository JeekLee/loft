package com.jeeklee.loft.world.domain.model.studio;

import com.jeeklee.loft.shared.annotation.CheckReturnValue;

@CheckReturnValue
public record StudioNeon(String studioId, NeonSign sign) {}
