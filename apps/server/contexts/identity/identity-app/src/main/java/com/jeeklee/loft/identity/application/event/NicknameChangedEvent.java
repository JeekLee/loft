package com.jeeklee.loft.identity.application.event;

import com.jeeklee.loft.identity.domain.model.user.UserId;

/**
 * Published when a user's nickname as others see it changes (first nickname included): {@code displayName} is the
 * normalized name and {@code tag} the 4-digit discriminator, so {@code displayName#tag} is the full nickname. Not
 * published when the same nickname is set again or the change fails. Carries the new state so a consumer (the world
 * actor, M2 W5) need not read the user back.
 *
 * <p>Published by {@code NicknameService.set} after the save has committed (the service has no surrounding
 * transaction). A listener that must stay correct if a caller ever wraps it in one uses {@code
 * @TransactionalEventListener(phase = AFTER_COMMIT, fallbackExecution = true)}.
 */
public record NicknameChangedEvent(UserId userId, String displayName, String tag) {
    public String userIdValue() {
        return userId.value();
    }
}
