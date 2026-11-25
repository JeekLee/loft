package com.jeeklee.loft.playback.application.dto;

import lombok.NonNull;

public record PlaybackAddedByDto(
        @NonNull String id, @NonNull String name) {}
