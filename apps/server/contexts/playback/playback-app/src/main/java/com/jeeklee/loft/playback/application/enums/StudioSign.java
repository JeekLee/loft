package com.jeeklee.loft.playback.application.enums;

import com.jeeklee.loft.playback.application.dto.PlaybackStateView;

/** Display derived solely from the studio channel's published playback state (M23 R18). */
public enum StudioSign {
    OFF,
    LISTEN,
    LIVE;

    public static StudioSign from(PlaybackStateView state) {
        var playing = state.nowPlaying();
        return playing == null ? OFF : playing.item().perform() ? LIVE : LISTEN;
    }
}
