package com.jeeklee.loft.social.domain.model.request;

import com.jeeklee.loft.social.domain.model.common.UserId;

import com.jeeklee.loft.shared.annotation.CheckReturnValue;
import java.time.Instant;

@CheckReturnValue
public record FriendRequest(UserId requester, UserId addressee, Status status, Instant createdAt) {
    public enum Status {
        PENDING,
        DECLINED
    }

    public FriendRequest decline() {
        return new FriendRequest(requester, addressee, Status.DECLINED, createdAt);
    }
}
