package com.jeeklee.loft.world.application.port;

import com.jeeklee.loft.world.domain.model.FloorId;
import com.jeeklee.loft.world.domain.model.ParticipantId;
import com.jeeklee.loft.world.domain.model.StudioEntry;

/**
 * Where studio changes enter the world (M4 S5). {@code world-infra} turns the studio BC's committed events into these
 * calls, one at a time and in order; the realtime adapter implements it by telling the world actor (and, for {@link
 * #notice}, by writing to the user's sockets). Implementations must only enqueue.
 */
public interface StudioFeed {

    /** {@code studio} is active with this state (allocated, renamed, locked or unlocked). */
    void changed(StudioEntry studio);

    /** {@code studioId} ended (revoked or returned): everyone inside comes out at the door. */
    void closed(String studioId);

    /** A new allocation floor. */
    void floorAdded(FloorId floor);

    /** A stored notice for {@code participant} (approved, rejected, revoked), pushed live if they are connected. */
    void notice(ParticipantId participant, StudioNotice notice);

    /**
     * The whole directory as it is now (startup, and the periodic reconcile that repairs a change whose re-read
     * failed). Idempotent: studios that did not change are left alone, studios missing from it are closed.
     */
    void reload(StudioDirectory.Loaded loaded);
}
