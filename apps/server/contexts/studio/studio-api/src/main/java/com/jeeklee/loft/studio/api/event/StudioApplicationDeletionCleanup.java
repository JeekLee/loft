package com.jeeklee.loft.studio.api.event;

import com.jeeklee.loft.shared.support.event.DeliveryContext;
import com.jeeklee.loft.shared.support.event.IntegrationEventListener;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Name/JSON adapter for the synchronous legacy deletion phase. */
@Component("studioApplicationDeletionCleanupEvents")
@RequiredArgsConstructor
public class StudioApplicationDeletionCleanup {
    private final com.jeeklee.loft.studio.application.service.StudioApplicationDeletionCleanup
            studioApplicationDeletionCleanup;

    public record User(String userId) {}

    @IntegrationEventListener(
            value = "identity.user-deleted-cleanup",
            after = "social.account-deleted",
            consumer = "studio.application-deleted")
    public void onUserDeleted(User event, DeliveryContext context) {
        studioApplicationDeletionCleanup.onUserDeleted(event.userId());
    }
}
