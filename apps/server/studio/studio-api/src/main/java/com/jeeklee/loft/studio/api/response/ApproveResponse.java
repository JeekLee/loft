package com.jeeklee.loft.studio.api.response;

import com.jeeklee.loft.studio.application.service.AllocatedStudio;
import io.swagger.v3.oas.annotations.media.Schema;

/** {@code POST /api/admin/studio-applications/{id}/approve}: the new studio and where it sits. */
@Schema(name = "StudioApproveResult")
public record ApproveResponse(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "The new studio's id (UUID v7)")
        String studioId,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, example = "2")
        int floor,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, example = "1")
        int slot) {

    public static ApproveResponse of(AllocatedStudio allocated) {
        return new ApproveResponse(
                allocated.studioId().value(),
                allocated.location().floor().value(),
                allocated.location().slot().value());
    }
}
