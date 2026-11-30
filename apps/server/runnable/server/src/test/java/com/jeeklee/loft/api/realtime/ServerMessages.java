package com.jeeklee.loft.api.realtime;

import com.jeeklee.loft.protocol.v1.ServerMessage;

/** Test compatibility fixture; the production EMPTY mapper belongs to playback API. */
public final class ServerMessages {

    private ServerMessages() {}

    /**
     * The EMPTY playback state (M5 Ruling R19): channel_id "", version 0, nothing playing, no scope. The reply to a
     * RequestPlayback the server cannot serve; never an Error, which the client would read as the answer to another
     * pending request.
     */
    public static ServerMessage emptyPlayback() {
        return com.jeeklee.loft.playback.api.realtime.PlaybackMessages.empty();
    }
}
