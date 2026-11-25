package com.jeeklee.loft.identity.application.event;

import com.jeeklee.loft.identity.domain.model.user.UserId;

/**
 * Published after an account is deleted. Listeners drop what still points at the user (other sessions, open
 * sockets). Published inside the deleting transaction: listeners that must only act on a committed delete use
 * {@code @TransactionalEventListener}.
 */
public record UserDeletedEvent(UserId userId) {
    public String userIdValue() {
        return userId.value();
    }
}
