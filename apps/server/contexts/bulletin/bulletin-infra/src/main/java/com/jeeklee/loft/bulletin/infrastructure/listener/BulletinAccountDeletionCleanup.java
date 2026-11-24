package com.jeeklee.loft.bulletin.infrastructure.listener;

import com.jeeklee.loft.bulletin.application.service.BulletinAccountService;
import com.jeeklee.loft.bulletin.domain.model.common.AuthorId;
import com.jeeklee.loft.identity.application.event.UserDeletedEvent;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
@RequiredArgsConstructor
class BulletinAccountDeletionCleanup {
    private final BulletinAccountService accounts;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    void onUserDeleted(UserDeletedEvent event) {
        accounts.deleteUser(new AuthorId(event.userId().value()));
    }
}
