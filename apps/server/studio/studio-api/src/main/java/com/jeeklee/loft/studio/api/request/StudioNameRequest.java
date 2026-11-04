package com.jeeklee.loft.studio.api.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

/** {@code PUT /api/me/studio/name} body. The rule is checked by the use case (STU-009). */
@Schema(name = "StudioNameRequest")
public record StudioNameRequest(
        @Schema(
                requiredMode = Schema.RequiredMode.REQUIRED,
                description = "New studio name, 1-20 characters on one line after trimming (NFC)",
                example = "루나의 작업실")
        @NotNull
        String name) {}
