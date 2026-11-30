package com.jeeklee.loft.studio.api.event;

import com.jeeklee.loft.shared.support.event.InProcessIntegrationEvents;
import com.jeeklee.loft.studio.application.event.StudioAnnouncementsChanged;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.*;

/** Retains the legacy synchronous after-commit path, including fallback execution. */
@Component
@RequiredArgsConstructor
public class LegacyAnnouncementEvents {
    private final InProcessIntegrationEvents inProcessIntegrationEvents;

    public record Announcements(String studioId) {}

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void changed(StudioAnnouncementsChanged event) {
        inProcessIntegrationEvents.publish("studio.announcements-changed", new Announcements(event.studioIdValue()));
    }
}
