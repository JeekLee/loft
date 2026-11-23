package com.jeeklee.loft.playback.api.response;

import com.jeeklee.loft.playback.application.service.NowPlayingView;
import io.swagger.v3.oas.annotations.media.Schema;

/** The playing item: its position is {@code serverNow - startedAtServerMs - delayMs} (negative: not started yet). */
@Schema(name = "NowPlaying")
public record NowPlayingResponse(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) PlaybackItemResponse item,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Server epoch ms the item starts at")
        long startedAtServerMs,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "D fixed for this item at its start")
        int delayMs,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean fromPlaylist) {

    public static NowPlayingResponse of(NowPlayingView now) {
        return new NowPlayingResponse(
                PlaybackItemResponse.of(now.item()), now.startedAtServerMs(), now.delayMs(), now.fromPlaylist());
    }
}
