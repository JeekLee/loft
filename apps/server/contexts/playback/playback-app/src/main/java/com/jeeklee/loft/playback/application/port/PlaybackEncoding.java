package com.jeeklee.loft.playback.application.port;

import com.jeeklee.loft.playback.application.dto.RealtimePlaybackState;

/** Pure wire mapping contract; the API mapper supplies bytes without resolving audiences or delivering them. */
public interface PlaybackEncoding {
    byte[] encode(RealtimePlaybackState state);

    byte[] emptyFrame();
}
