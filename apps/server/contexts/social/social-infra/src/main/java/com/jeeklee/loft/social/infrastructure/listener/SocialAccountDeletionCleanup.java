package com.jeeklee.loft.social.infrastructure.listener;

import com.jeeklee.loft.identity.application.event.UserDeletedEvent;
import com.jeeklee.loft.social.application.service.SocialService;
import com.jeeklee.loft.social.domain.model.common.UserId;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.*;

@Component
@RequiredArgsConstructor
class SocialAccountDeletionCleanup {
    private final SocialService socialService;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    void deleted(UserDeletedEvent e) {
        socialService.forget(UserId.of(e.userId().value()));
    }
}
