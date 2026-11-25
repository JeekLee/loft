package com.jeeklee.loft.playback.application.dto;

import lombok.NonNull;
import org.jspecify.annotations.Nullable;

public record LibraryResolvedDto(
        @NonNull String url,
        @NonNull String trackId,
        @NonNull String title,
        @NonNull String artist,
        @Nullable String artworkUrl) {}
