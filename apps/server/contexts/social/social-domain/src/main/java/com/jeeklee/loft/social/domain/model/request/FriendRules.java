package com.jeeklee.loft.social.domain.model.request;

import static com.jeeklee.loft.social.domain.exception.SocialErrorCode.*;

import com.jeeklee.loft.shared.exception.ExceptionCreator;

public final class FriendRules {
    private FriendRules() {}

    public enum Result {
        SENT,
        FRIENDS;

        public static Result of(String value) {
            return valueOf(value);
        }
    }

    public static Result request(
            boolean repeated, boolean mutual, boolean accepts, int mine, int theirs, int outgoing) {
        if (repeated) return Result.SENT;
        if (mine >= 200 || theirs >= 200) throw ExceptionCreator.create(FRIEND_LIMIT);
        if (mutual) return Result.FRIENDS;
        if (!accepts) throw ExceptionCreator.create(REQUESTS_DISABLED);
        if (outgoing >= 50) throw ExceptionCreator.create(OUTGOING_LIMIT);
        return Result.SENT;
    }
}
