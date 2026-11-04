package com.jeeklee.loft.world.application.port;

import com.jeeklee.loft.world.domain.event.WorldReply;
import com.jeeklee.loft.world.domain.model.ConnectionId;

/**
 * Where the world actor sends what it produces. Called on the actor thread: implementations must only enqueue
 * (non-blocking, no I/O, no waiting on a slow client) and return. The realtime adapter turns these into protobuf
 * frames.
 */
public interface WorldOutbox {

    /** A direct reply to one connection (wire seq 0). */
    void reply(ConnectionId to, WorldReply reply);

    /** A floor event for every listed connection: sequenced with its floor seq, or a bubble/emote with seq 0. */
    void broadcast(FloorBroadcast broadcast);

    /**
     * A listener's new audible set (at most every fourth tick, only when it changed; wire seq 0). The voice adapter
     * (M3 V5) applies it to the listener's subscriptions and tells the client; until then nothing consumes it.
     */
    default void audibleSet(AudibleSet update) {}
}
