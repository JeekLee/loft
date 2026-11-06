package com.jeeklee.loft.studio.api.request;

import io.swagger.v3.oas.annotations.media.Schema;
import org.jspecify.annotations.Nullable;

/** Exactly one lookup key, validated by the regulars use case. */
@Schema(name = "StudioRegularRequest", description = "Provide exactly one of nickname or userId")
public record StudioRegularRequest(
        @Schema(
                example = "루나#0427",
                description = "Exact NFC name and four-digit tag; no partial or case-insensitive search")
        @Nullable
        String nickname,

        @Schema(example = "0190a3b2-0000-7000-8000-000000000001") @Nullable
        String userId) {}
