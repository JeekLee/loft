package com.jeeklee.loft.moderation.api.response;

import com.jeeklee.loft.moderation.application.service.ReportView;
import com.jeeklee.loft.moderation.domain.model.report.ReportReason;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import org.jspecify.annotations.Nullable;

/** One report in the admin list (planner contract). */
@Schema(name = "AdminReport")
public record ReportResponse(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String id,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String reporterId,

        @Schema(
                requiredMode = Schema.RequiredMode.REQUIRED,
                types = {"string", "null"},
                description = "Reporter's nickname now (name#tag); null once the account is deleted")
        @Nullable
        String reporterName,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String targetId,

        @Schema(
                requiredMode = Schema.RequiredMode.REQUIRED,
                types = {"string", "null"},
                description = "Target's nickname now (name#tag); null once the account is deleted")
        @Nullable
        String targetName,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) ReportReason reason,

        @Schema(
                requiredMode = Schema.RequiredMode.REQUIRED,
                types = {"string", "null"})
        @Nullable
        String detail,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) ReportContextResponse context,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, format = "date-time")
        Instant createdAt,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) ReportSubjectResponse subject) {

    public static ReportResponse of(ReportView view) {
        return new ReportResponse(
                view.id().value(),
                view.reporterId().value(),
                view.reporterName(),
                view.targetId().value(),
                view.targetName(),
                view.reason(),
                view.detail(),
                ReportContextResponse.of(view.context()),
                view.createdAt(),
                ReportSubjectResponse.of(view.subject()));
    }
}
