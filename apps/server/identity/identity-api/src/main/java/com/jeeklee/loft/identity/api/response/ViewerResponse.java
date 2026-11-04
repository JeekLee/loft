package com.jeeklee.loft.identity.api.response;

import com.jeeklee.loft.identity.domain.model.Role;
import com.jeeklee.loft.identity.domain.model.User;
import io.swagger.v3.oas.annotations.media.Schema;
import org.jspecify.annotations.Nullable;

/**
 * The logged-in user ({@code Viewer} in the plan's REST contract and in the web). Ids are strings.
 * {@code nickname} is required and nullable; springdoc cannot say "a $ref or null", so {@code
 * IdentityApiGroupConfig} rewrites it to {@code oneOf: [ViewerNickname, null]}.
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
                description = "null until onboarding (no nickname yet)")
        @Nullable
        NicknameResponse nickname) {

    public static ViewerResponse of(User user) {
        return new ViewerResponse(
                user.id().value(),
                user.email(),
                user.role(),
                user.nickname().map(NicknameResponse::of).orElse(null));
    }
}
