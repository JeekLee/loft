package com.jeeklee.loft.moderation.application.repository;

import com.jeeklee.loft.moderation.domain.model.block.Block;
import com.jeeklee.loft.moderation.domain.model.common.MemberId;

/** Port for the {@link Block} aggregate (one row per (blocker, blocked)). Reads for screens: {@code BlockDao}. */
public interface BlockRepository {

    /**
     * Serializes changes to {@code blocker}'s blocks until the surrounding transaction ends, so concurrent adds by the
     * same blocker cannot both pass the 200 cap.
     */
    void lockBlocksOf(MemberId blocker);

    boolean exists(MemberId blocker, MemberId blocked);

    int countByBlocker(MemberId blocker);

    /** Inserts a block that does not exist yet. */
    void add(Block block);

    /** Removes the block; false when there was none. */
    boolean remove(MemberId blocker, MemberId blocked);

    /** Removes every block {@code member} made or received; returns how many. */
    int removeAllInvolving(MemberId member);
}
