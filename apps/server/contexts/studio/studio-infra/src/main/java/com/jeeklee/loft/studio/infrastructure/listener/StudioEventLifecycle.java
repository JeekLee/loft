package com.jeeklee.loft.studio.infrastructure.listener;

import com.jeeklee.loft.identity.application.event.UserDeletedEvent;
import com.jeeklee.loft.studio.application.event.*;
import com.jeeklee.loft.studio.application.service.StudioEventService;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.*;

@Component
@RequiredArgsConstructor
class StudioEventLifecycle {
    private final StudioEventService studioEventService;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void returned(StudioReturned event) {
        studioEventService.closeStudio(event.studioId().value());
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void revoked(StudioRevoked event) {
        studioEventService.closeStudio(event.studioId().value());
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void deleted(UserDeletedEvent event) {
        studioEventService.deleteOwner(UUID.fromString(event.userId().value()));
    }
}
