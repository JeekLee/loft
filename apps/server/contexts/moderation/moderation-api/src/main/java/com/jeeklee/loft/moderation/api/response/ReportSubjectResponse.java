package com.jeeklee.loft.moderation.api.response;

import com.jeeklee.loft.moderation.application.dto.ReportSubjectView;
import io.swagger.v3.oas.annotations.media.Schema;
import org.jspecify.annotations.Nullable;

@Schema(name = "AdminReportSubject")
public record ReportSubjectResponse(
        @Schema(
                requiredMode = Schema.RequiredMode.REQUIRED,
                allowableValues = {"MEMBER", "DOOR_PHOTO", "MESSAGE"})
        String kind,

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

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) long currentPhotoVersion,

        @Schema(
                requiredMode = Schema.RequiredMode.REQUIRED,
                description = "The reported 쪽지 as filed (kind MESSAGE); null for the other kinds")
        @Nullable
        ReportMessageResponse message) {
    public static ReportSubjectResponse of(ReportSubjectView v) {
        var message = v.message();
        return new ReportSubjectResponse(
                v.kind(),
                v.studioId(),
                v.studioName(),
                v.floor(),
                v.slot(),
                v.photoVersion(),
                v.currentPhotoVersion(),
                message == null ? null : ReportMessageResponse.of(message));
    }
}
