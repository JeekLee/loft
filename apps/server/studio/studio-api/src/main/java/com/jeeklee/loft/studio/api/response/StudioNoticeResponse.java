package com.jeeklee.loft.studio.api.response;

import com.jeeklee.loft.studio.domain.model.FloorSlot;
import com.jeeklee.loft.studio.domain.model.NoticeKind;
import com.jeeklee.loft.studio.domain.model.Reason;
import com.jeeklee.loft.studio.domain.model.StudioNotice;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import org.jspecify.annotations.Nullable;

/** An allocation result the viewer has not acknowledged yet ({@code StudioNotice} in the web). */
@Schema(name = "StudioNotice")
public record StudioNoticeResponse(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Notice id (UUID v7)")
        String id,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) NoticeKind kind,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "The studio's or application's name")
        String studioName,

        @Schema(
                requiredMode = Schema.RequiredMode.REQUIRED,
                nullable = true,
                description = "Set for REJECTED and REVOKED, null for APPROVED")
        @Nullable
        String reason,

        @Schema(
                requiredMode = Schema.RequiredMode.REQUIRED,
                nullable = true,
                description = "Set for APPROVED and REVOKED, null for REJECTED")
        @Nullable
        Integer floor,

        @Schema(
                requiredMode = Schema.RequiredMode.REQUIRED,
                nullable = true,
                description = "Set for APPROVED and REVOKED, null for REJECTED")
        @Nullable
        Integer slot,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Instant createdAt) {

    public static StudioNoticeResponse of(StudioNotice notice) {
        Reason reason = notice.reason();
        FloorSlot location = notice.location();
        return new StudioNoticeResponse(
                notice.id().value(),
                notice.kind(),
                notice.studioName().value(),
                reason == null ? null : reason.value(),
                location == null ? null : location.floor().value(),
                location == null ? null : location.slot().value(),
                notice.createdAt());
    }
}
