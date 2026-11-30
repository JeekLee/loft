package com.jeeklee.loft.world.application.event;

import lombok.NonNull;

/** Accepted world-stage transition, never a playback request. Epochs are process-local and never replayed. */
public record StageFact(
        @NonNull String studioId,
        @NonNull String itemId,
        @NonNull String performerId,
        long stageVersion,
        @NonNull String worldEpoch,
        @NonNull String reason) {}
