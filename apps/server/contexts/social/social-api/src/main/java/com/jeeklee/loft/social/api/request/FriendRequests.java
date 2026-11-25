package com.jeeklee.loft.social.api.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

public final class FriendRequests {
    private FriendRequests() {}

    @Schema(name = "FriendRequestCreate")
    public record Create(@Nullable UUID userId, @Nullable String handle) {}

    @Schema(name = "FriendSettings")
    public record Settings(
            @NotNull @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            Boolean acceptsRequests) {}

    @Schema(name = "FriendRequestResult")
    public record Result(
            @Schema(
                    requiredMode = Schema.RequiredMode.REQUIRED,
                    allowableValues = {"SENT", "FRIENDS"})
            String result) {}
}
