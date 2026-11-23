package com.jeeklee.loft.social.application.event;

import com.jeeklee.loft.social.domain.model.common.UserId;
import java.time.Instant;

/** Published inside the social mutation transaction for atomic notification storage. */
public record FriendRequestClosed(UserId requester, UserId addressee, Instant requestCreatedAt, Outcome outcome) {
    public enum Outcome {
        ACCEPTED,
        DECLINED,
        CANCELLED
    }
}
