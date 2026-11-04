package com.jeeklee.loft.studio.api.response;

import io.swagger.v3.oas.annotations.media.Schema;

/** {@code POST /api/studio-applications} → 201. */
@Schema(name = "StudioApplicationCreated")
public record ApplicationCreatedResponse(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Application id (UUID v7)")
        String id) {}
