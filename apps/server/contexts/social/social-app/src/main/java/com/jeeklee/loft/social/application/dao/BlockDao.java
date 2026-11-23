package com.jeeklee.loft.social.application.dao;

import com.jeeklee.loft.social.domain.model.block.Block;
import com.jeeklee.loft.social.domain.model.common.UserId;
import java.util.List;

/** Read-only block queries. */
public interface BlockDao {

    /** One bounded pairwise check, regardless of which direction owns the block. */
    boolean existsEitherWay(UserId a, UserId b);

    /** Whether {@code blocker} blocked {@code blocked} (one direction; M22 message tells the two apart, MSG-006/004). */
    boolean exists(UserId blocker, UserId blocked);

    /** The blocks {@code blocker} made, newest first. */
    List<Block> blocksBy(UserId blocker);
}
