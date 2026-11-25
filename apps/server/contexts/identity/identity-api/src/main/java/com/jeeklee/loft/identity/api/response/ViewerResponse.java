package com.jeeklee.loft.identity.api.response;

import com.jeeklee.loft.identity.application.dto.UserData;
import com.jeeklee.loft.identity.application.dto.UserData.AvatarData;
import io.swagger.v3.oas.annotations.media.Schema;
import org.jspecify.annotations.Nullable;

/**
 * The logged-in user ({@code Viewer} in the plan's REST contract and in the web). Ids are strings.
 * {@code nickname} and {@code avatar} are required and nullable; springdoc cannot say "a $ref or null", so {@code
 * IdentityApiGroupConfig} rewrites them to {@code oneOf: [<schema>, null]}.
 */
@Schema(name = "Viewer")
public record ViewerResponse(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "User id (UUID v7)")
        String id,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Google account email")
        String email,

        @Schema(
                requiredMode = Schema.RequiredMode.REQUIRED,
                allowableValues = {"USER", "ADMIN"})
        String role,

        @Schema(
                requiredMode = Schema.RequiredMode.REQUIRED,
                nullable = true,
                description = "null until the nickname step of onboarding")
        @Nullable
        NicknameResponse nickname,

        @Schema(
                requiredMode = Schema.RequiredMode.REQUIRED,
                nullable = true,
                description = "null until the avatar step of onboarding")
        @Nullable
        AvatarResponse avatar,

        @Schema(
                requiredMode = Schema.RequiredMode.REQUIRED,
                allowableValues = {"NICKNAME", "AVATAR", "COMPLETE"},
                description = "Next onboarding step: NICKNAME (no nickname yet), AVATAR (nickname set, no avatar yet)"
                        + " or COMPLETE. Until COMPLETE only the onboarding calls work and /ws answers 403 IDN-004.")
        String onboarding) {

    /**
     * @param avatar the user's look already resolved against the current manifest ({@code AvatarService.resolve}),
     *     or null before the avatar step
     */
    public static ViewerResponse of(UserData user, @Nullable AvatarData avatar) {
        return new ViewerResponse(
                user.id(),
                user.email(),
                user.role(),
                user.nickname() == null ? null : NicknameResponse.of(user.nickname()),
                avatar == null ? null : AvatarResponse.of(avatar),
                user.onboarding());
    }
}
