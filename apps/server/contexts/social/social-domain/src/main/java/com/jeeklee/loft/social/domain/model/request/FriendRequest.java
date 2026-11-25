package com.jeeklee.loft.social.domain.model.request;

import com.jeeklee.loft.shared.annotation.CheckReturnValue;
import com.jeeklee.loft.social.domain.model.common.UserId;
import java.time.Instant;
import lombok.NonNull;

@CheckReturnValue
public record FriendRequest(
        @NonNull UserId requester,
        @NonNull UserId addressee,
        @NonNull Status status,
        @NonNull Instant createdAt) {
    public enum Status {
        PENDING,
        DECLINED
    }

    public FriendRequest decline() {
        return new FriendRequest(requester, addressee, Status.DECLINED, createdAt);
    }
}
