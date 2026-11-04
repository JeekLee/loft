package com.jeeklee.loft.studio.api.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

/** Body of an admin's reject or revoke: the reason shown to the user. The rule is checked by the use case (STU-014). */
@Schema(name = "StudioReasonRequest")
public record ReasonRequest(
        @Schema(
                requiredMode = Schema.RequiredMode.REQUIRED,
                description = "Reason shown to the user, 1-200 characters after trimming",
                example = "작업실 이름이 규칙에 맞지 않아요")
        @NotNull
        String reason) {}
