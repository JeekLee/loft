package com.jeeklee.loft.studio.api.event;

import com.jeeklee.loft.shared.support.event.DeliveryContext;
import com.jeeklee.loft.shared.support.event.IntegrationEventListener;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Name/JSON adapter for the synchronous legacy deletion phase. */
@Component("studioOwnerDeletionCleanupEvents")
@RequiredArgsConstructor
public class StudioOwnerDeletionCleanup {
    private final com.jeeklee.loft.studio.application.service.StudioOwnerDeletionCleanup studioOwnerDeletionCleanup;

    public record User(String userId) {}

    @IntegrationEventListener(value = "identity.user-deleting", consumer = "studio.owner-deleting")
    public void onUserDeleted(User event, DeliveryContext context) {
        studioOwnerDeletionCleanup.deleted(event.userId());
    }
}
