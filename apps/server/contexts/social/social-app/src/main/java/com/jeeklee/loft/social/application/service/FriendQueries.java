package com.jeeklee.loft.social.application.service;

import com.jeeklee.loft.social.application.dao.BlockDao;
import com.jeeklee.loft.social.application.dao.SocialDao;
import com.jeeklee.loft.social.domain.model.common.UserId;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Public relationship reads for other BCs (M22: notification resolves a performer's friends without social tables). */
@Service
@RequiredArgsConstructor
public class FriendQueries {

    @Transactional(readOnly = true)
    public Set<UUID> friendsOfUser(UUID user) {
        return friendsOf(new UserId(user)).stream().map(UserId::value).collect(Collectors.toUnmodifiableSet());
    }

    public boolean blockedEitherWayUsers(UUID a, UUID b) {
        return blockedEitherWay(new UserId(a), new UserId(b));
    }

    private final SocialDao socialDao;
    private final BlockDao blockDao;

    /** The current friends of {@code user}, ids only. */
    @Transactional(readOnly = true)
    public Set<UserId> friendsOf(UserId user) {
        return Set.copyOf(socialDao.friends(user));
    }

    /** Whether either of them blocked the other. */
    public boolean blockedEitherWay(UserId a, UserId b) {
        return blockDao.existsEitherWay(a, b);
    }
}
