package com.jeeklee.loft.moderation.api.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

/** The owner and photo version are intentionally absent: the server derives both. */
@Schema(name = "ReportSubjectRequest")
public record ReportSubjectRequest(
        @NotNull
        @Schema(
                requiredMode = Schema.RequiredMode.REQUIRED,
                allowableValues = {"DOOR_PHOTO"})
        String kind,

        @NotNull @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
        String studioId) {}
