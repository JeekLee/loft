package com.jeeklee.loft.studio.api.response;

import com.jeeklee.loft.studio.application.port.MemberName;
import com.jeeklee.loft.studio.domain.model.common.MemberId;
import io.swagger.v3.oas.annotations.media.Schema;
import org.jspecify.annotations.Nullable;

/**
 * An applicant or owner on the admin screens ({@code StudioUserRef} in the web). {@code name} and {@code tag} are
 * the current nickname; both are null when the account was deleted.
 */
@Schema(name = "StudioUserRef")
public record StudioUserRefResponse(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "User id (UUID v7)")
        String userId,

        @Schema(
                requiredMode = Schema.RequiredMode.REQUIRED,
                nullable = true,
                description = "Nickname name; null when the account no longer exists")
        @Nullable
        String name,

        @Schema(
                requiredMode = Schema.RequiredMode.REQUIRED,
                nullable = true,
                description = "Four-digit nickname tag; null when the account no longer exists",
                example = "0427")
        @Nullable
        String tag) {

    public static StudioUserRefResponse of(MemberId member, @Nullable MemberName name) {
        return new StudioUserRefResponse(
                member.value(), name == null ? null : name.name(), name == null ? null : name.tag());
    }
}
