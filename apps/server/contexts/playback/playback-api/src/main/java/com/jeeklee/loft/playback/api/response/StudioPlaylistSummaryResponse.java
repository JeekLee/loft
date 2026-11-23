package com.jeeklee.loft.playback.api.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "StudioPlaylistSummary")
public record StudioPlaylistSummaryResponse(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String studioId,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String name,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int count) {}
