package com.jeeklee.loft.world.application.port;

import com.jeeklee.loft.world.domain.model.floor.FloorId;
import com.jeeklee.loft.world.domain.model.studio.StudioEntry;

/**
 * Where studio changes enter the world (M4 S5). {@code world-infra} turns the studio BC's committed events into these
 * calls, one at a time and in order; the realtime adapter implements it by telling the world actor. Implementations must only enqueue.
 */
public interface StudioFeed {
    /** Start collecting changes that must follow the initial snapshot. */
    default void beginBootstrap() {}

    /** A committed delta; completion includes all of its scheduled retries. */
    default java.util.concurrent.CompletableFuture<Void> trackDelta() {
        return new java.util.concurrent.CompletableFuture<>();
    }

    /** Install the snapshot, then await successfully applied bootstrap-covered deltas. */
    default void completeBootstrap(StudioDirectory.Loaded loaded) {
        reload(loaded);
    }

    /** {@code studio} is active with this state (allocated, renamed, locked or unlocked). */
    void changed(StudioEntry studio);

    /** {@code studioId} ended (revoked or returned): everyone inside comes out at the door. */
    void closed(String studioId);

    /** A new allocation floor. */
    void floorAdded(FloorId floor);

    /**
     * The whole directory as it is now (startup, and the periodic reconcile that repairs a change whose re-read
     * failed). Idempotent: studios that did not change are left alone, studios missing from it are closed.
     */
    void reload(StudioDirectory.Loaded loaded);
}
