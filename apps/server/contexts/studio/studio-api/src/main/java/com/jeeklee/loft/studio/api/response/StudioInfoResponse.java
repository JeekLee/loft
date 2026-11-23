package com.jeeklee.loft.studio.api.response;

import com.jeeklee.loft.studio.application.service.StudioAdminQueries.ActiveStudio;
import com.jeeklee.loft.studio.application.service.StudioView;
import com.jeeklee.loft.studio.domain.model.studio.DoorPlateColor;
import com.jeeklee.loft.studio.domain.model.common.MemberId;
import com.jeeklee.loft.studio.domain.model.studio.StudioKind;
import io.swagger.v3.oas.annotations.media.Schema;
import org.jspecify.annotations.Nullable;

/** Public information only: no intro, credentials or lock version. */
@Schema(name = "StudioInfo")
public record StudioInfoResponse(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String id,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) StudioKind kind,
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

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true) @org.jspecify.annotations.Nullable
        DoorPlateColor plateColor,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String doorIntro,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) long doorPhotoVersion,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String design) {
    public static StudioInfoResponse of(ActiveStudio active) {
        return of(active, false);
    }

    public static StudioInfoResponse of(ActiveStudio active, boolean viewerIsRegular) {
        StudioView studio = active.studio();
        MemberId owner = studio.ownerId();
        StudioUserRefResponse ref = owner == null ? null : StudioUserRefResponse.of(owner, active.owner());
        return new StudioInfoResponse(
                studio.studioId().value(),
                studio.kind(),
                studio.name().value(),
                ref == null ? null : new StudioOwnerResponse(ref.name(), ref.tag()),
                studio.location().floor().value(),
                studio.location().slot().value(),
                studio.locked(),
                viewerIsRegular,
                studio.plateColor(),
                studio.doorIntro().value(),
                studio.doorPhotoVersion(),
                studio.design().id());
    }
}
