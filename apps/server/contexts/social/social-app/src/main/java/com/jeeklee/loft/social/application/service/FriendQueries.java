package com.jeeklee.loft.social.application.service;

import com.jeeklee.loft.social.application.dao.SocialDao;
import com.jeeklee.loft.social.application.port.SocialBlocks;
import com.jeeklee.loft.social.domain.model.common.UserId;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Public relationship reads for other BCs (M22: notification resolves a performer's friends without social tables). */
@Service
public class FriendQueries {
    private final SocialDao reads;
    private final SocialBlocks blocks;

    public FriendQueries(SocialDao reads, SocialBlocks blocks) {
        this.reads = reads;
        this.blocks = blocks;
    }

    /** The current friends of {@code user}, ids only. */
    @Transactional(readOnly = true)
    public Set<UserId> friendsOf(UserId user) {
        return Set.copyOf(reads.friends(user));
    }

    /** Whether either of them blocked the other. */
    public boolean blockedEitherWay(UserId a, UserId b) {
        return blocks.eitherWay(a, b);
    }
}
