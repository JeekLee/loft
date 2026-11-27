package com.jeeklee.loft.api.realtime;

import com.jeeklee.loft.protocol.v1.PlaybackState;
import com.jeeklee.loft.protocol.v1.ServerMessage;

/** Direct replies to one client. Direct replies always carry {@code seq = 0} (ADR-0004). */
public final class ServerMessages {

    private static final long DIRECT_REPLY_SEQ = 0L;

    private ServerMessages() {}

    /**
     * The EMPTY playback state (M5 Ruling R19): channel_id "", version 0, nothing playing, no scope. The reply to a
     * RequestPlayback the server cannot serve; never an Error, which the client would read as the answer to another
     * pending request.
     */
    public static ServerMessage emptyPlayback() {
        return ServerMessage.newBuilder()
                .setSeq(DIRECT_REPLY_SEQ)
                .setPlaybackState(PlaybackState.getDefaultInstance())
                .build();
    }
}
