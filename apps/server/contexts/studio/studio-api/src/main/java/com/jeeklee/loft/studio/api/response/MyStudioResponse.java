package com.jeeklee.loft.studio.api.response;

import com.jeeklee.loft.studio.application.dto.StudioData;
import io.swagger.v3.oas.annotations.media.Schema;

/** The viewer's own active studio ({@code MyStudio} in the web). */
@Schema(name = "MyStudio")
public record MyStudioResponse(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Studio id (UUID v7)")
        String id,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String name,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String intro,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Floor number, 2 and up", example = "2")
        int floor,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Slot on the floor, 1-4", example = "1")
        int slot,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "True while a password is set")
        boolean locked,

        @Schema(
                allowableValues = {"VIOLET", "MINT", "AMBER", "PINK", "SKY", "ORANGE", "LEAF", "BONE"},
                requiredMode = Schema.RequiredMode.REQUIRED,
                nullable = true)
        @org.jspecify.annotations.Nullable
        String plateColor,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String doorIntro,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) long doorPhotoVersion,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String design) {

    public static MyStudioResponse of(StudioData studio) {
        return new MyStudioResponse(
                studio.studioId(),
                studio.name(),
                studio.intro(),
                studio.floor(),
                studio.slot(),
                studio.locked(),
                studio.plateColor(),
                studio.doorIntro(),
                studio.doorPhotoVersion(),
                studio.design());
    }
}
