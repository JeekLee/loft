package com.jeeklee.loft.identity.api.response;

import com.jeeklee.loft.identity.domain.model.user.AvatarAppearance;
import com.jeeklee.loft.identity.domain.model.user.OnboardingStep;
import com.jeeklee.loft.identity.domain.model.user.Role;
import com.jeeklee.loft.identity.domain.model.user.User;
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

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Role role,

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
                description = "Next onboarding step: NICKNAME (no nickname yet), AVATAR (nickname set, no avatar yet)"
                        + " or COMPLETE. Until COMPLETE only the onboarding calls work and /ws answers 403 IDN-004.")
        OnboardingStep onboarding) {

    /**
     * @param avatar the user's look already resolved against the current manifest ({@code AvatarService.resolve}),
     *     or null before the avatar step
     */
    public static ViewerResponse of(User user, @Nullable AvatarAppearance avatar) {
        return new ViewerResponse(
                user.id().value(),
                user.email(),
                user.role(),
                user.nicknameIfSet().map(NicknameResponse::of).orElse(null),
                avatar == null ? null : AvatarResponse.of(avatar),
                user.onboardingStep());
    }
}
