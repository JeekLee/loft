package com.jeeklee.loft.studio.api.response;

import com.jeeklee.loft.studio.application.dto.PendingApplicationData;
import com.jeeklee.loft.studio.application.dto.StudioApplicationData;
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

    public static AdminStudioApplicationResponse of(PendingApplicationData pending) {
        StudioApplicationData application = pending.application();
        return new AdminStudioApplicationResponse(
                application.id(),
                StudioUserRefResponse.of(application.applicant(), pending.applicant()),
                application.name(),
                application.intro(),
                application.submittedAt());
    }
}
