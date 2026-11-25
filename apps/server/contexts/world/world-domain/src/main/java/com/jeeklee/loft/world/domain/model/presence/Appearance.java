package com.jeeklee.loft.world.domain.model.presence;

import com.jeeklee.loft.shared.annotation.CheckReturnValue;
import lombok.NonNull;

/**
 * Layered avatar look as manifest option ids. The world does not validate ids: identity stores validated ids and
 * replaces ids missing from the manifest with defaults on read (R11).
 */
@CheckReturnValue
public record Appearance(
        @NonNull String skin,
        @NonNull String hairStyle,
        @NonNull String hairColor,
        @NonNull String outfit,
        @NonNull String accessory) {}
