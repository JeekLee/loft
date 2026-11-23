package com.jeeklee.loft.studio.infrastructure.lifecycle;

import com.jeeklee.loft.identity.application.event.UserDeletedEvent;
import com.jeeklee.loft.studio.application.event.*;
import com.jeeklee.loft.studio.application.service.StudioEventService;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.*;

@Component
class StudioEventLifecycle {
    private final StudioEventService service;

    StudioEventLifecycle(StudioEventService service) {
        this.service = service;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void returned(StudioReturned event) {
        service.closeStudio(event.studioId().value());
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void revoked(StudioRevoked event) {
        service.closeStudio(event.studioId().value());
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void deleted(UserDeletedEvent event) {
        service.deleteOwner(UUID.fromString(event.userId().value()));
    }
}
