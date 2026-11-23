package com.jeeklee.loft.identity.api.request;

import com.jeeklee.loft.identity.domain.model.user.AvatarAppearance;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

/**
 * {@code PUT /api/me/avatar} body: one option id per axis of the avatar manifest
 * ({@code assets/art/avatar/avatar-manifest.json}, {@code axes[].options[].id}). Whether the ids exist is checked by
 * the use case (IDN-006), not here.
 */
@Schema(name = "AvatarRequest")
public record AvatarRequest(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Manifest axis skin", example = "tone-2")
        @NotNull
        String skin,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Manifest axis hairStyle", example = "short")
        @NotNull
        String hairStyle,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Manifest axis hairColor", example = "brown")
        @NotNull
        String hairColor,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Manifest axis outfit", example = "tee")
        @NotNull
        String outfit,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Manifest axis accessory", example = "none")
        @NotNull
        String accessory) {

    public AvatarAppearance toAppearance() {
        return new AvatarAppearance(skin, hairStyle, hairColor, outfit, accessory);
    }
}
