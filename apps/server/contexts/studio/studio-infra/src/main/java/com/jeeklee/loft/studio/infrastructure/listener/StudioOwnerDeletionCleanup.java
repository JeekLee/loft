package com.jeeklee.loft.studio.infrastructure.listener;

import com.jeeklee.loft.identity.application.event.UserDeletedEvent;
import com.jeeklee.loft.studio.application.service.StudioAllocationService;
import com.jeeklee.loft.studio.domain.model.common.MemberId;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Return an owner's allocation in the deleting transaction; normal StudioReturned cleanup closes playback. The use
 * case takes the allocation lock before it looks for the studio, so an approval of the same account that is still
 * in flight either commits first (and its studio is returned here) or waits and is refused with {@code STU-040}
 * (TD-015).
 */
@Component
class StudioOwnerDeletionCleanup {
    private final StudioAllocationService allocation;

    StudioOwnerDeletionCleanup(StudioAllocationService allocation) {
        this.allocation = allocation;
    }

    @TransactionalEventListener(phase = TransactionPhase.BEFORE_COMMIT)
    void deleted(UserDeletedEvent event) {
        allocation.returnStudioOfDeletedAccount(new MemberId(event.userId().value()));
    }
}
