package com.jeeklee.loft.social.application.dao;

import com.jeeklee.loft.social.domain.model.common.UserId;
import com.jeeklee.loft.social.domain.model.request.FriendRequest;
import java.util.*;

/** Current relationship and setting reads; implemented by the social persistence adapter. */
public interface SocialDao {
    Set<UserId> friends(UserId me);

    Optional<java.time.Instant> friendshipStartedAt(UserId a, UserId b);

    List<FriendRequest> requests(UserId me);

    boolean accepts(UserId me);

    /** One friendship check; adapters answer it with a single keyed lookup. */
    default boolean areFriends(UserId a, UserId b) {
        return friends(a).contains(b);
    }
}
