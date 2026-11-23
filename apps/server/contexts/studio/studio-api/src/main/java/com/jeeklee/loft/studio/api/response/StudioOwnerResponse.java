package com.jeeklee.loft.studio.api.response;

import io.swagger.v3.oas.annotations.media.Schema;
import org.jspecify.annotations.Nullable;

/** The current owner display name, following StudioUserRef's deleted-account null semantics. */
@Schema(name = "StudioOwner")
public record StudioOwnerResponse(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true) @Nullable
        String name,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true) @Nullable
        String tag) {}
