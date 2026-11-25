package com.jeeklee.loft.playback.application.dto;

import lombok.NonNull;
import org.jspecify.annotations.Nullable;

public record LibraryPlaybackInput(
        @NonNull String source,
        @Nullable String url,
        int durationMs,
        @Nullable String uploadId) {}
