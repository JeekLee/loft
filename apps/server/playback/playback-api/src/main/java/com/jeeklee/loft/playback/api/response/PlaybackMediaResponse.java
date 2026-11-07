package com.jeeklee.loft.playback.api.response;

import com.jeeklee.loft.playback.application.port.MediaUrls.ItemMedia;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import org.jspecify.annotations.Nullable;

/** An uploaded item's short-lived read URLs (ruling R9; refetch before {@code expiresAt}). */
@Schema(name = "PlaybackMedia")
public record PlaybackMediaResponse(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String audioUrl,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true) @Nullable
        String coverUrl,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "When the URLs stop working")
        Instant expiresAt,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true) @Nullable
        Integer encoderDelaySamples,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true) @Nullable
        Integer encoderPaddingSamples) {

    public static PlaybackMediaResponse of(ItemMedia media) {
        return new PlaybackMediaResponse(
                media.audioUrl(),
                media.coverUrl(),
                media.expiresAt(),
                media.encoderDelaySamples(),
                media.encoderPaddingSamples());
    }
}
