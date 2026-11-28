package com.jeeklee.loft.social.application.event;

import com.jeeklee.loft.social.domain.model.common.UserId;

/**
 * Published when {@code blocker} starts blocking {@code blocked} (not when the block already existed). Published inside
 * the use case's transaction: consumers (the world actor, M3 V5) use {@code
 * @TransactionalEventListener(phase = AFTER_COMMIT)} so a rolled-back block changes nothing.
 */
public record UserBlocked(UserId blocker, UserId blocked) {
    public String blockerValue() {
        return blocker.toString();
    }

    public String blockedValue() {
        return blocked.toString();
    }
}
