package com.jeeklee.loft.social.infrastructure.repository.jpa.custom;

import com.jeeklee.loft.social.domain.model.common.UserId;
import com.jeeklee.loft.social.domain.model.request.FriendRequest;
import java.time.Instant;

public interface JpaSocialFriendshipRepositoryCustom {
    void settings(UserId me, boolean accepts);

    void request(FriendRequest request);

    void befriend(UserId a, UserId b, Instant at);
}
