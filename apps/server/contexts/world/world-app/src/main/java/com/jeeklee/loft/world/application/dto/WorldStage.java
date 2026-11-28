package com.jeeklee.loft.world.application.dto;

import lombok.NonNull;

/** Primitive stage notification for delivery observers. */
public record WorldStage(
        @NonNull String kind,
        @NonNull String studioId,
        @NonNull String itemId,
        @NonNull String performer) {}
