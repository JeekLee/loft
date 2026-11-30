package com.jeeklee.loft.notification.api.event;

import com.jeeklee.loft.shared.support.event.DeliveryContext;
import com.jeeklee.loft.shared.support.event.IntegrationEventListener;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Name/JSON adapter for the synchronous legacy deletion phase. */
@Component("notificationAccountDeletionCleanupEvents")
@RequiredArgsConstructor
public class NotificationAccountDeletionCleanup {
    private final com.jeeklee.loft.notification.application.service.NotificationAccountDeletionCleanup
            notificationAccountDeletionCleanup;

    public record User(String userId) {}

    @IntegrationEventListener(value = "identity.user-deleted-cleanup", consumer = "notification.user-deleted")
    public void onUserDeleted(User event, DeliveryContext context) {
        notificationAccountDeletionCleanup.deleted(event.userId());
    }
}
