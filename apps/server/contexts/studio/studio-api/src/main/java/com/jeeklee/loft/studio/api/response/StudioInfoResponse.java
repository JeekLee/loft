package com.jeeklee.loft.studio.api.response;

import com.jeeklee.loft.studio.application.dto.ActiveStudioData;
import com.jeeklee.loft.studio.application.dto.StudioData;
import io.swagger.v3.oas.annotations.media.Schema;
import org.jspecify.annotations.Nullable;

/** Public information only: no intro, credentials or lock version. */
@Schema(name = "StudioInfo")
public record StudioInfoResponse(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String id,

        @Schema(
                allowableValues = {"PUBLIC", "ALLOCATED"},
                requiredMode = Schema.RequiredMode.REQUIRED)
        String kind,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String name,

        @Schema(
                requiredMode = Schema.RequiredMode.REQUIRED,
                nullable = true,
                description = "Null for a public studio; null name/tag for a deleted owner")
        @Nullable
        StudioOwnerResponse owner,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int floorNumber,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int slot,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean locked,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean viewerIsRegular,

        @Schema(
                allowableValues = {"VIOLET", "MINT", "AMBER", "PINK", "SKY", "ORANGE", "LEAF", "BONE"},
                requiredMode = Schema.RequiredMode.REQUIRED,
                nullable = true)
        @org.jspecify.annotations.Nullable
        String plateColor,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String doorIntro,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) long doorPhotoVersion,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String design) {
    public static StudioInfoResponse of(ActiveStudioData active) {
        return of(active, false);
    }

    public static StudioInfoResponse of(ActiveStudioData active, boolean viewerIsRegular) {
        StudioData studio = active.studio();
        String owner = studio.ownerId();
        StudioUserRefResponse ref = owner == null ? null : StudioUserRefResponse.of(owner, active.owner());
        return new StudioInfoResponse(
                studio.studioId(),
                studio.kind(),
                studio.name(),
                ref == null ? null : new StudioOwnerResponse(ref.name(), ref.tag()),
                studio.floor(),
                studio.slot(),
                studio.locked(),
                viewerIsRegular,
                studio.plateColor(),
                studio.doorIntro(),
                studio.doorPhotoVersion(),
                studio.design());
    }
}
