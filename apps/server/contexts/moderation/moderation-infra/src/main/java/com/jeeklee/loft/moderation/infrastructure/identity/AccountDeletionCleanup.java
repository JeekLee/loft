package com.jeeklee.loft.moderation.infrastructure.identity;

import com.jeeklee.loft.identity.application.event.UserDeletedEvent;
import com.jeeklee.loft.moderation.application.service.BlockService;
import com.jeeklee.loft.moderation.domain.model.common.MemberId;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * A deleted account's blocks go with it, both directions (it can no longer be seen or heard). Reports stay: they are
 * the record of what happened (ruling R12). Runs after the delete commits; {@link BlockService#forget} writes in its
 * own transaction.
 */
@Slf4j
@Component
class AccountDeletionCleanup {

    private final BlockService blocks;

    AccountDeletionCleanup(BlockService blocks) {
        this.blocks = blocks;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    void onUserDeleted(UserDeletedEvent event) {
        try {
            int removed = blocks.forget(new MemberId(event.userId().value()));
            log.info("Account deleted, {} block(s) involving it removed", removed);
        } catch (RuntimeException e) {
            // The delete has committed and the client got its answer. Leftover rows only name an id nobody uses again;
            // they show as null names in the other user's list and still count toward their cap. An unexpected infra
            // failure,
            // so error (5xx-like), not warn.
            log.error("Account deleted but its blocks could not be removed", e);
        }
    }
}
