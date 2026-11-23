package com.jeeklee.loft.moderation.application.dao;

import com.jeeklee.loft.moderation.domain.model.block.Block;
import com.jeeklee.loft.moderation.domain.model.common.MemberId;
import java.util.List;

/** Read-only block queries. */
public interface BlockDao {

    /** One bounded pairwise check, regardless of which direction owns the block. */
    boolean existsEitherWay(MemberId a, MemberId b);

    /** Whether {@code blocker} blocked {@code blocked} (one direction; M22 message tells the two apart, MSG-006/004). */
    boolean exists(MemberId blocker, MemberId blocked);

    /** The blocks {@code blocker} made, newest first. */
    List<Block> blocksBy(MemberId blocker);
}
