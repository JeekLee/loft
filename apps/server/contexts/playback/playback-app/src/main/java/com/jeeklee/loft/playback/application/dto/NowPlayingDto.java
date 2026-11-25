package com.jeeklee.loft.playback.application.dto;

import lombok.NonNull;

/** The playing item: its position is {@code serverNow - startedAtServerMs - delayMs} (negative: not started yet). */
public record NowPlayingDto(@NonNull PlaybackItemDto item, long startedAtServerMs, int delayMs, boolean fromPlaylist) {

    public static NowPlayingDto of(NowPlayingView now) {
        return new NowPlayingDto(
                PlaybackItemDto.of(now.item()), now.startedAtServerMs(), now.delayMs(), now.fromPlaylist());
    }
}
