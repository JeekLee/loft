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

    /** A floor event with its floor seq, for every listed connection. */
    void broadcast(FloorBroadcast broadcast);
}
