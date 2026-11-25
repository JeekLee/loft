package com.jeeklee.loft.world.domain.model.presence;

import com.jeeklee.loft.shared.annotation.CheckReturnValue;
import lombok.NonNull;

/** How others see a person: nickname name only, the 4-digit tag (no {@code #}) and the avatar look. */
@CheckReturnValue
public record Profile(
        @NonNull String displayName,
        @NonNull String tag,
        @NonNull Appearance appearance) {}
