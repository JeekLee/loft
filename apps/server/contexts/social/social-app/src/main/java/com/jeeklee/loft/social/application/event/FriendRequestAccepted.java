package com.jeeklee.loft.social.application.event;

import com.jeeklee.loft.social.domain.model.common.UserId;
import java.time.Instant;

/** Published inside the social mutation transaction for atomic notification storage. */
public record FriendRequestAccepted(UserId requester, UserId addressee, Instant friendshipCreatedAt) {
    public java.util.UUID requesterId() {
        return requester.value();
    }

    public java.util.UUID addresseeId() {
        return addressee.value();
    }
}
