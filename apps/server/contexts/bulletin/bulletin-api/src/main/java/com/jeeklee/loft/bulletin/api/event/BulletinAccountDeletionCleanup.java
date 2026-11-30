package com.jeeklee.loft.bulletin.api.event;

import com.jeeklee.loft.shared.support.event.DeliveryContext;
import com.jeeklee.loft.shared.support.event.IntegrationEventListener;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Name/JSON adapter for the synchronous legacy deletion phase. */
@Component("bulletinAccountDeletionCleanupEvents")
@RequiredArgsConstructor
public class BulletinAccountDeletionCleanup {
    private final com.jeeklee.loft.bulletin.application.service.BulletinAccountDeletionCleanup
            bulletinAccountDeletionCleanup;

    public record User(String userId) {}

    @IntegrationEventListener(value = "identity.user-deleted-before-sessions", consumer = "bulletin.user-deleted")
    public void onUserDeleted(User event, DeliveryContext context) {
        bulletinAccountDeletionCleanup.onUserDeleted(event.userId());
    }
}
