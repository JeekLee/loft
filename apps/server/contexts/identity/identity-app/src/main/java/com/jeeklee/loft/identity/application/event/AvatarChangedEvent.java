package com.jeeklee.loft.identity.application.event;

import com.jeeklee.loft.identity.domain.model.user.AvatarAppearance;
import com.jeeklee.loft.identity.domain.model.user.UserId;

/**
 * Published when a user's avatar look changes (the first one included); not when the same look is set again or the
 * change fails. Carries the new look (all ids valid in the manifest) so a consumer (the world actor, M2 W5) need not
 * read the user back.
 *
 * <p>Published by {@code AvatarService.set} after the save has committed (the service has no surrounding
 * transaction). A listener that must stay correct if a caller ever wraps it in one uses {@code
 * @TransactionalEventListener(phase = AFTER_COMMIT, fallbackExecution = true)}.
 */
public record AvatarChangedEvent(UserId userId, AvatarAppearance appearance) {
    public String userIdValue() {
        return userId.value();
    }
}
