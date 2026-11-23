package com.jeeklee.loft.social.application.repository;

import com.jeeklee.loft.social.domain.model.common.UserId;
import com.jeeklee.loft.social.domain.model.request.FriendRequest;

import java.time.Instant;
import java.util.*;

public interface SocialRepository extends com.jeeklee.loft.social.application.dao.SocialDao {
    /** Serializes social changes, including synchronous block cleanup, until commit. */
    void lock();

    Set<UserId> friends(UserId me);

    List<FriendRequest> requests(UserId me);

    boolean accepts(UserId me);

    void settings(UserId me, boolean accepts);

    void request(FriendRequest request);

    void removeRequest(UserId from, UserId to);

    void befriend(UserId a, UserId b, Instant at);

    boolean unfriend(UserId a, UserId b);

    void forget(UserId me);
}
