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
     * A listener's new audible set (at most every fourth tick, only when it changed; wire seq 0), for that listener's
     * connection only. It is always produced by a later command than the Snapshot/FloorChanged/StudioEntered of the
     * same join, reconnect, ride or snapshot request, so an implementation that keeps one FIFO per connection puts it
     * on the wire after that baseline (the client resets its version there, M3 V6).
     */
    void audibleSet(AudibleSet update);
}
