package com.jeeklee.loft.world.application.port;

import com.jeeklee.loft.world.application.dto.AudibleSet;
import com.jeeklee.loft.world.application.dto.FloorBroadcast;
import com.jeeklee.loft.world.application.dto.PerformState;
import com.jeeklee.loft.world.application.dto.StageChange;
import com.jeeklee.loft.world.domain.event.WorldReply;
import com.jeeklee.loft.world.domain.model.presence.ConnectionId;

/**
 * Where the world actor sends what it produces. Called on the actor thread: implementations must only enqueue
 * (non-blocking, no I/O, no waiting on a slow client) and return. The realtime adapter turns these into protobuf
 * frames.
 */
public interface WorldOutbox {

    void performState(PerformState state);

    /** A room baseline and its stage must be queued together before other baseline observers run. */
    default void roomBaseline(ConnectionId to, WorldReply reply, PerformState state) {
        reply(to, reply);
        performState(state);
    }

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

    /**
     * A stage began or ended (M22 FWS): queued after the command's other output, in actor order. Implementations hand
     * it to their own thread; nothing here may wait or call playback.
     */
    void stageChanged(StageChange change);
}
