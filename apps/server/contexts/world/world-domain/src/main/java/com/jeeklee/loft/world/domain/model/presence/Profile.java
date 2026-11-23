package com.jeeklee.loft.world.domain.model.presence;

import com.jeeklee.loft.shared.annotation.CheckReturnValue;

/** How others see a person: nickname name only, the 4-digit tag (no {@code #}) and the avatar look. */
@CheckReturnValue
public record Profile(String displayName, String tag, Appearance appearance) {}
