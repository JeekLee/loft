package com.jeeklee.loft.playback.api.response;

import io.swagger.v3.oas.annotations.media.Schema;

/** Who added an item: their user id and their name when they added it (ruling R17). */
@Schema(name = "PlaybackAddedBy")
public record PlaybackAddedByResponse(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String userId,

        @Schema(
                requiredMode = Schema.RequiredMode.REQUIRED,
                description = "Their nickname name (no #tag) when they added it")
        String name) {}
