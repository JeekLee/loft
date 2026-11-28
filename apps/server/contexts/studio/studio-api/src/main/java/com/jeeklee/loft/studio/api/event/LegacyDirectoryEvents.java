package com.jeeklee.loft.studio.api.event;

import com.jeeklee.loft.shared.support.event.InProcessIntegrationEvents;
import com.jeeklee.loft.studio.application.event.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.*;

@Component
@RequiredArgsConstructor
public class LegacyDirectoryEvents {
    private final InProcessIntegrationEvents inProcessIntegrationEvents;

    public record Studio(String studioId) {}

    public record Floor(String floor) {}

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onAllocated(StudioAllocated event) {
        inProcessIntegrationEvents.publish("studio.directory-changed", new Studio(event.studioIdValue()));
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onAnnouncementsChanged(StudioAnnouncementsChanged event) {
        inProcessIntegrationEvents.publish("studio.directory-changed", new Studio(event.studioIdValue()));
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onDesignChanged(StudioDesignChanged event) {
        inProcessIntegrationEvents.publish("studio.directory-changed", new Studio(event.studioIdValue()));
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onDoorChanged(StudioDoorChanged event) {
        inProcessIntegrationEvents.publish("studio.directory-changed", new Studio(event.studioIdValue()));
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onRenamed(StudioRenamed event) {
        inProcessIntegrationEvents.publish("studio.directory-changed", new Studio(event.studioIdValue()));
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onLockChanged(StudioLockChanged event) {
        inProcessIntegrationEvents.publish("studio.directory-changed", new Studio(event.studioIdValue()));
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onRevoked(StudioRevoked event) {
        inProcessIntegrationEvents.publish("studio.directory-closed", new Studio(event.studioIdValue()));
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onReturned(StudioReturned event) {
        inProcessIntegrationEvents.publish("studio.directory-closed", new Studio(event.studioIdValue()));
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onFloorAdded(FloorAdded event) {
        inProcessIntegrationEvents.publish("studio.floor-added", new Floor(String.valueOf(event.floorValue())));
    }
}
