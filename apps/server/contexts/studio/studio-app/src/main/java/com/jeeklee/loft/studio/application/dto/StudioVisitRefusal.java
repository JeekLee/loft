package com.jeeklee.loft.studio.application.dto;

import lombok.NonNull;

/** Primitive presentation of the studio-owned gathering visit refusal. */
public record StudioVisitRefusal(
        @NonNull String code,
        @NonNull String message,
        @NonNull String type) {}
