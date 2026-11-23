package com.jeeklee.loft.world.domain.model.presence;

import com.jeeklee.loft.shared.annotation.CheckReturnValue;

/**
 * Layered avatar look as manifest option ids. The world does not validate ids: identity stores validated ids and
 * replaces ids missing from the manifest with defaults on read (R11).
 */
@CheckReturnValue
public record Appearance(String skin, String hairStyle, String hairColor, String outfit, String accessory) {}
