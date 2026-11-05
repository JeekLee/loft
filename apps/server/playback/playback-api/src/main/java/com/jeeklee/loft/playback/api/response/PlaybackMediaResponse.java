package com.jeeklee.loft.playback.api.response;

import com.jeeklee.loft.playback.application.port.MediaUrls.ItemMedia;
import com.jeeklee.loft.playback.domain.model.LyricsKind;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import org.jspecify.annotations.Nullable;

/** An uploaded item's short-lived read URLs and lyrics (ruling R9; refetch before {@code expiresAt}). */
@Schema(name = "PlaybackMedia")
public record PlaybackMediaResponse(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String audioUrl,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true) @Nullable
        String coverUrl,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true, description = "Plain text or LRC")
        @Nullable
        String lyrics,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) LyricsKind lyricsKind,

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
                media.lyrics(),
                media.lyricsKind(),
                media.expiresAt(),
                media.encoderDelaySamples(),
                media.encoderPaddingSamples());
    }
}
