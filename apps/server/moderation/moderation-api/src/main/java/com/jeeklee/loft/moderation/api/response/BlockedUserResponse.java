package com.jeeklee.loft.moderation.api.response;

import com.jeeklee.loft.moderation.application.service.BlockedMember;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import org.jspecify.annotations.Nullable;

/** One row of {@code GET /api/me/blocks}. */
@Schema(name = "BlockedUser")
public record BlockedUserResponse(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "The blocked user's id (UUID string)")
        String userId,

        @Schema(
                requiredMode = Schema.RequiredMode.REQUIRED,
                types = {"string", "null"},
                description = "Nickname name now; null once the account is deleted",
                example = "루나")
        @Nullable
        String name,

        @Schema(
                requiredMode = Schema.RequiredMode.REQUIRED,
                types = {"string", "null"},
                description = "4-digit tag now; null once the account is deleted",
                example = "0427")
        @Nullable
        String tag,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, format = "date-time", description = "When the block began")
        Instant blockedAt) {

    public static BlockedUserResponse of(BlockedMember member) {
        return new BlockedUserResponse(
                member.id().value(),
                member.nickname() == null ? null : member.nickname().name(),
                member.nickname() == null ? null : member.nickname().tag(),
                member.blockedAt());
    }
}
