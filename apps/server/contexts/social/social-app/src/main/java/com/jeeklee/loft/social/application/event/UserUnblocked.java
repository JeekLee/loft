package com.jeeklee.loft.social.application.event;

import com.jeeklee.loft.social.domain.model.common.UserId;

/**
 * Published when {@code blocker} stops blocking {@code blocked} (not when there was no block). Consumed like {@link
 * UserBlocked}: {@code @TransactionalEventListener(phase = AFTER_COMMIT)}. The cleanup after an account deletion
 * publishes nothing: the deleted user leaves the world anyway.
 */
public record UserUnblocked(UserId blocker, UserId blocked) {
    public String blockerValue() {
        return blocker.toString();
    }

    public String blockedValue() {
        return blocked.toString();
    }
}
