package com.jeeklee.loft.playback.application.dto;

import lombok.NonNull;
import org.jspecify.annotations.Nullable;

public record QueueAddInput(
        @NonNull String source,

        @Nullable String url,

        @Nullable Integer durationMs,

        @Nullable String uploadId,

        @Nullable Boolean perform) {}
