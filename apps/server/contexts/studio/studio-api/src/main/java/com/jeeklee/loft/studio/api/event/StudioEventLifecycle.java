package com.jeeklee.loft.studio.api.event;

import com.jeeklee.loft.shared.support.event.DeliveryContext;
import com.jeeklee.loft.shared.support.event.IntegrationEventListener;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Name/JSON adapter for the synchronous legacy deletion phase. */
@Component("studioEventLifecycleEvents")
@RequiredArgsConstructor
public class StudioEventLifecycle {
    private final com.jeeklee.loft.studio.application.service.StudioEventOwnerDeletionCleanup
            studioEventOwnerDeletionCleanup;

    public record User(String userId) {}

    @IntegrationEventListener(
            value = "identity.user-deleted-cleanup",
            after = "studio.application-deleted",
            consumer = "studio.events-owner-deleted")
    public void onUserDeleted(User event, DeliveryContext context) {
        studioEventOwnerDeletionCleanup.deleted(event.userId());
    }
}
