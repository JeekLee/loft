package com.jeeklee.loft.studio.infrastructure.door;

import com.jeeklee.loft.identity.application.event.UserDeletedEvent;
import com.jeeklee.loft.studio.application.event.StudioReturned;
import com.jeeklee.loft.studio.application.event.StudioRevoked;
import com.jeeklee.loft.studio.application.repository.StudioRepository;
import com.jeeklee.loft.studio.application.service.StudioDoorService;
import com.jeeklee.loft.studio.domain.model.MemberId;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
class DoorPhotoCleanup {
    private final StudioDoorService doors;
    private final StudioRepository studios;

    DoorPhotoCleanup(StudioDoorService doors, StudioRepository studios) {
        this.doors = doors;
        this.studios = studios;
    }

    @TransactionalEventListener(phase = TransactionPhase.BEFORE_COMMIT)
    public void returned(StudioReturned event) {
        doors.cleanup(event.studioId());
    }

    @TransactionalEventListener(phase = TransactionPhase.BEFORE_COMMIT)
    public void revoked(StudioRevoked event) {
        doors.cleanup(event.studioId());
    }

    @TransactionalEventListener(phase = TransactionPhase.BEFORE_COMMIT)
    public void deleted(UserDeletedEvent event) {
        MemberId owner = new MemberId(event.userId().value());
        studios.findActiveByOwner(owner).ifPresent(studio -> doors.removeAsAdmin(studio.id()));
    }
}
