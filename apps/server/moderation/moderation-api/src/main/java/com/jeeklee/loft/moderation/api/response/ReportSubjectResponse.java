package com.jeeklee.loft.moderation.api.response;

import com.jeeklee.loft.moderation.application.service.ReportSubjectView;
import com.jeeklee.loft.moderation.domain.model.ReportSubject;
import io.swagger.v3.oas.annotations.media.Schema;
import org.jspecify.annotations.Nullable;

@Schema(name = "AdminReportSubject")
public record ReportSubjectResponse(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) ReportSubject.Kind kind,

        @Schema(
                requiredMode = Schema.RequiredMode.REQUIRED,
                types = {"string", "null"})
        @Nullable
        String studioId,

        @Schema(
                requiredMode = Schema.RequiredMode.REQUIRED,
                types = {"string", "null"})
        @Nullable
        String studioName,

        @Schema(
                requiredMode = Schema.RequiredMode.REQUIRED,
                types = {"integer", "null"})
        @Nullable
        Integer floor,

        @Schema(
                requiredMode = Schema.RequiredMode.REQUIRED,
                types = {"integer", "null"})
        @Nullable
        Integer slot,

        @Schema(
                requiredMode = Schema.RequiredMode.REQUIRED,
                types = {"integer", "null"})
        @Nullable
        Long photoVersion,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) long currentPhotoVersion) {
    public static ReportSubjectResponse of(ReportSubjectView v) {
        return new ReportSubjectResponse(
                v.kind(), v.studioId(), v.studioName(), v.floor(), v.slot(), v.photoVersion(), v.currentPhotoVersion());
    }
}
