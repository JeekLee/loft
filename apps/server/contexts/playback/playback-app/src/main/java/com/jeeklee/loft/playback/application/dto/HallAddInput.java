package com.jeeklee.loft.playback.application.dto;

import org.jspecify.annotations.Nullable;

public record HallAddInput(
        @Nullable String source,

        @Nullable String uploadId,

        @Nullable String url,

        @Nullable Integer durationMs) {}
