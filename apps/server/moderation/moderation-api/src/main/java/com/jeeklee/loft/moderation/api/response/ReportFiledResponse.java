package com.jeeklee.loft.moderation.api.response;

import io.swagger.v3.oas.annotations.media.Schema;

/** {@code POST /api/reports} answer. */
@Schema(name = "ReportFiled")
public record ReportFiledResponse(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "The new report's id (UUID v7 string)")
        String id) {}
