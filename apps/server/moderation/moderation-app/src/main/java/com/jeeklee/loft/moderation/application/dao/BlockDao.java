package com.jeeklee.loft.moderation.application.dao;

import com.jeeklee.loft.moderation.domain.model.Block;
import com.jeeklee.loft.moderation.domain.model.MemberId;
import java.util.List;

/** Read-only block queries. */
public interface BlockDao {

    /** One bounded pairwise check, regardless of which direction owns the block. */
    boolean existsEitherWay(MemberId a, MemberId b);

    /** The blocks {@code blocker} made, newest first. */
    List<Block> blocksBy(MemberId blocker);
}
