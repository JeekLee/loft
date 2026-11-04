package com.jeeklee.loft.playback.api.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import org.jspecify.annotations.Nullable;

/** {@code PUT …/delay} body: the listener delay D, applied from the next item. */
@Schema(name = "DelayRequest")
public record DelayRequest(
        @Schema(
                requiredMode = Schema.RequiredMode.REQUIRED,
                description = "400-1500 ms in steps of 50 (PLY-009 otherwise)",
                example = "500")
        @NotNull
        @Nullable
        Integer delayMs) {}
