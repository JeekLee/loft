package com.jeeklee.loft.social.infrastructure.identity;

import com.jeeklee.loft.identity.application.event.UserDeletedEvent;
import com.jeeklee.loft.social.application.service.SocialService;
import com.jeeklee.loft.social.domain.model.common.UserId;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.*;

@Component
class SocialAccountDeletionCleanup {
    private final SocialService social;

    SocialAccountDeletionCleanup(SocialService social) {
        this.social = social;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    void deleted(UserDeletedEvent e) {
        social.forget(UserId.of(e.userId().value()));
    }
}
