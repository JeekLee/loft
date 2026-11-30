package com.jeeklee.loft.social.application.event;

import com.jeeklee.loft.social.domain.model.common.UserId;
import java.time.Instant;

/** Recorded as a durable producer fact inside the social mutation transaction. */
public record FriendRequestClosed(UserId requester, UserId addressee, Instant requestCreatedAt, Outcome outcome) {

    public java.util.UUID requesterId() {
        return requester.value();
    }

    public java.util.UUID addresseeId() {
        return addressee.value();
    }

    public enum Outcome {
        ACCEPTED,
        DECLINED,
        CANCELLED
    }
}
