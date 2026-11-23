package com.jeeklee.loft.social.application.repository;

import com.jeeklee.loft.social.domain.model.block.Block;
import com.jeeklee.loft.social.domain.model.common.UserId;

/** Port for the {@link Block} aggregate (one row per (blocker, blocked)). Reads for screens: {@code BlockDao}. */
public interface BlockRepository {

    /**
     * Serializes changes to {@code blocker}'s blocks until the surrounding transaction ends, so concurrent adds by the
     * same blocker cannot both pass the 200 cap.
     */
    void lockBlocksOf(UserId blocker);

    boolean exists(UserId blocker, UserId blocked);

    int countByBlocker(UserId blocker);

    /** Inserts a block that does not exist yet. */
    void add(Block block);

    /** Removes the block; false when there was none. */
    boolean remove(UserId blocker, UserId blocked);

    /** Removes every block {@code member} made or received; returns how many. */
    int removeAllInvolving(UserId member);
}
