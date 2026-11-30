package com.jeeklee.loft.social.application.service;

import com.jeeklee.loft.social.application.dao.BlockDao;
import com.jeeklee.loft.social.application.dao.SocialDao;
import com.jeeklee.loft.social.domain.model.common.UserId;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Public relationship reads for other BCs (M22: notification resolves a performer's friends without social tables). */
@Service
@RequiredArgsConstructor
public class FriendQueriesTransactions {

    private final SocialDao socialDao;
    private final BlockDao blockDao;

    /** The current friends of {@code user}, ids only. */
    @Transactional(readOnly = true)
    public Set<UserId> friendsOf(UserId user) {
        return Set.copyOf(socialDao.friends(user));
    }

    @Transactional(readOnly = true)
    public java.util.Optional<java.time.Instant> friendshipStartedAt(UserId a, UserId b) {
        return socialDao.friendshipStartedAt(a, b);
    }

    /** Whether either of them blocked the other. */
    public boolean blockedEitherWay(UserId a, UserId b) {
        return blockDao.existsEitherWay(a, b);
    }
}
