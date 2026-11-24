package com.jeeklee.loft.playback.application.dto;

/** The playing item and its timing (proto {@code NowPlaying}): position = serverNow − startedAt − delay. */
public record NowPlayingView(ItemView item, long startedAtServerMs, int delayMs, boolean fromPlaylist) {
    public NowPlayingView(ItemView item, long startedAtServerMs, int delayMs) {
        this(item, startedAtServerMs, delayMs, false);
    }
}
