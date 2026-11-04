package com.jeeklee.loft.moderation.application.dao;

import com.jeeklee.loft.moderation.domain.model.Block;
import com.jeeklee.loft.moderation.domain.model.MemberId;
import java.util.List;

/** Read-only block queries. */
public interface BlockDao {

    /** The blocks {@code blocker} made, newest first. */
    List<Block> blocksBy(MemberId blocker);

    /** Every block {@code member} made or received. */
    List<Block> blocksInvolving(MemberId member);
}
