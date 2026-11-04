package com.jeeklee.loft.playback.api.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import org.jspecify.annotations.Nullable;

/**
 * {@code POST /api/studios/{studioId}/playback/skip} body: the item the caller saw playing. When it is no longer the
 * playing item (it ended or someone skipped it first) the skip is {@code PLY-007} and moves nothing.
 */
@Schema(name = "SkipRequest")
public record SkipRequest(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) @NotNull @Nullable
        String itemId) {}
