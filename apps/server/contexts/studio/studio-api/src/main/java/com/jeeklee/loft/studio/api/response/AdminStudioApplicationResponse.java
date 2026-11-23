package com.jeeklee.loft.studio.api.response;

import com.jeeklee.loft.studio.application.service.StudioAdminQueries.PendingApplication;
import com.jeeklee.loft.studio.domain.model.application.StudioApplication;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;

/** A pending application on the admin screen ({@code AdminStudioApplication} in the web). */
@Schema(name = "AdminStudioApplication")
public record AdminStudioApplicationResponse(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Application id (UUID v7)")
        String id,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) StudioUserRefResponse applicant,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String name,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String intro,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Instant submittedAt) {

    public static AdminStudioApplicationResponse of(PendingApplication pending) {
        StudioApplication application = pending.application();
        return new AdminStudioApplicationResponse(
                application.id().value(),
                StudioUserRefResponse.of(application.applicant(), pending.applicant()),
                application.name().value(),
                application.intro().value(),
                application.submittedAt());
    }
}
