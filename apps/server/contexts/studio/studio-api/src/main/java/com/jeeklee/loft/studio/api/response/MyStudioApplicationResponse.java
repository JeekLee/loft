package com.jeeklee.loft.studio.api.response;

import com.jeeklee.loft.studio.domain.model.application.StudioApplication;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;

/** The viewer's pending application ({@code MyStudioApplication} in the web). */
@Schema(name = "MyStudioApplication")
public record MyStudioApplicationResponse(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Application id (UUID v7)")
        String id,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String name,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String intro,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, allowableValues = "PENDING")
        String status,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Instant submittedAt) {

    public static MyStudioApplicationResponse of(StudioApplication application) {
        return new MyStudioApplicationResponse(
                application.id().value(),
                application.name().value(),
                application.intro().value(),
                application.status().name(),
                application.submittedAt());
    }
}
