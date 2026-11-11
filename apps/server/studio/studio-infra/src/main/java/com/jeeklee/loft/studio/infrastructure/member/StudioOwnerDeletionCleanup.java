package com.jeeklee.loft.studio.infrastructure.member;

import com.jeeklee.loft.identity.application.event.UserDeletedEvent;
import com.jeeklee.loft.studio.application.service.StudioAllocationService;
import com.jeeklee.loft.studio.application.service.StudioQueries;
import com.jeeklee.loft.studio.domain.model.MemberId;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/** Return an owner's allocation in the deleting transaction; normal StudioReturned cleanup closes playback. */
@Component
class StudioOwnerDeletionCleanup {
    private final StudioQueries studios;
    private final StudioAllocationService allocation;

    StudioOwnerDeletionCleanup(StudioQueries studios, StudioAllocationService allocation) {
        this.studios = studios;
        this.allocation = allocation;
    }

    @TransactionalEventListener(phase = TransactionPhase.BEFORE_COMMIT)
    void deleted(UserDeletedEvent event) {
        MemberId owner = new MemberId(event.userId().value());
        if (studios.ownedActive(owner).isPresent()) {
            allocation.returnStudio(owner);
        }
    }
}
