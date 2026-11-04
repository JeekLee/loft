package com.jeeklee.loft.playback.api.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

/** {@code PUT …/{itemId}/position} body: the new index among the waiting items (clamped). */
@Schema(name = "PositionRequest")
public record PositionRequest(
        @Schema(
                requiredMode = Schema.RequiredMode.REQUIRED,
                description = "0 = next; past the end = last",
                example = "0")
        @NotNull
        Integer index) {}
