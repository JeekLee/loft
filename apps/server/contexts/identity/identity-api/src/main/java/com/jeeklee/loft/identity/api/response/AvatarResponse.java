package com.jeeklee.loft.identity.api.response;

import com.jeeklee.loft.identity.domain.model.user.AvatarAppearance;
import io.swagger.v3.oas.annotations.media.Schema;

/**
 * The viewer's avatar look ({@code Viewer.avatar}): one option id per manifest axis, every id present in the current
 * manifest (an id a later manifest dropped is already replaced with the manifest default, ruling R11).
 */
@Schema(name = "ViewerAvatar")
public record AvatarResponse(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, example = "tone-2")
        String skin,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, example = "short")
        String hairStyle,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, example = "brown")
        String hairColor,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, example = "tee")
        String outfit,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, example = "none")
        String accessory) {

    public static AvatarResponse of(AvatarAppearance look) {
        return new AvatarResponse(look.skin(), look.hairStyle(), look.hairColor(), look.outfit(), look.accessory());
    }
}
