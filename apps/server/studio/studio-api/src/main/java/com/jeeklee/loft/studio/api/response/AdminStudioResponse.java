package com.jeeklee.loft.studio.api.response;

import com.jeeklee.loft.studio.application.service.StudioAdminQueries.ActiveStudio;
import com.jeeklee.loft.studio.application.service.StudioView;
import com.jeeklee.loft.studio.domain.model.MemberId;
import com.jeeklee.loft.studio.domain.model.StudioKind;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import org.jspecify.annotations.Nullable;

/**
 * An active studio on the admin screen ({@code AdminStudio} in the web): the public ones (no owner, never
 * allocated) and every allocated one. {@code owner} is required and nullable; {@code StudioApiGroupConfig} rewrites
 * it to {@code oneOf: [StudioUserRef, null]}.
 */
@Schema(name = "AdminStudio")
public record AdminStudioResponse(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Studio id: UUID v7, or public-1/public-2")
        String id,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) StudioKind kind,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Floor number (1 = hall)", example = "2")
        int floor,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Slot on the floor, 1-4", example = "1")
        int slot,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String name,

        @Schema(
                requiredMode = Schema.RequiredMode.REQUIRED,
                nullable = true,
                description = "The owner; null for a public studio")
        @Nullable
        StudioUserRefResponse owner,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean locked,

        @Schema(
                requiredMode = Schema.RequiredMode.REQUIRED,
                nullable = true,
                description = "When it was allocated; null for a public studio")
        @Nullable
        Instant allocatedAt,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) long doorPhotoVersion,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String design,

        @Schema(
                requiredMode = Schema.RequiredMode.REQUIRED,
                description = "Non-ended announcements (active and scheduled); zero while the feature is off")
        long announcementCount) {

    public static AdminStudioResponse of(ActiveStudio active) {
        StudioView studio = active.studio();
        MemberId owner = studio.ownerId();
        boolean allocated = studio.kind() == StudioKind.ALLOCATED;
        return new AdminStudioResponse(
                studio.studioId().value(),
                studio.kind(),
                studio.location().floor().value(),
                studio.location().slot().value(),
                studio.name().value(),
                owner == null ? null : StudioUserRefResponse.of(owner, active.owner()),
                studio.locked(),
                allocated ? studio.allocatedAt() : null,
                studio.doorPhotoVersion(),
                studio.design().id(),
                active.announcementCount());
    }
}
