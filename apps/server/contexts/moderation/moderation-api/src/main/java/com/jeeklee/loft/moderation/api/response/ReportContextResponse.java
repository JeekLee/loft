package com.jeeklee.loft.moderation.api.response;

import com.jeeklee.loft.moderation.application.dto.ReportContextView;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import org.jspecify.annotations.Nullable;

/** What the server captured when the report was filed (ruling R12). */
@Schema(name = "ReportContext")
public record ReportContextResponse(
        @Schema(
                requiredMode = Schema.RequiredMode.REQUIRED,
                types = {"string", "null"},
                description = "The target's nickname then (name#tag); null if they had none",
                example = "루나#0427")
        @Nullable
        String targetNickname,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, format = "date-time")
        Instant capturedAt,

        @Schema(
                requiredMode = Schema.RequiredMode.REQUIRED,
                types = {"string", "null"},
                description = "Floor both were on, when known")
        @Nullable
        String floorId,

        @Schema(
                requiredMode = Schema.RequiredMode.REQUIRED,
                description = "Reporter's position then; null when unknown")
        @Nullable
        ContextPositionResponse reporterPosition,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Target's position then; null when unknown")
        @Nullable
        ContextPositionResponse targetPosition) {

    static ReportContextResponse of(ReportContextView context) {
        return new ReportContextResponse(
                context.targetNickname(),
                context.capturedAt(),
                context.floorId(),
                ContextPositionResponse.of(context.reporterPosition()),
                ContextPositionResponse.of(context.targetPosition()));
    }
}
