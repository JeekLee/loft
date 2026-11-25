package com.jeeklee.loft.world.domain.model.studio;

import com.jeeklee.loft.shared.annotation.CheckReturnValue;
import lombok.NonNull;

@CheckReturnValue
public record StudioNeon(@NonNull String studioId, @NonNull NeonSign sign) {}
