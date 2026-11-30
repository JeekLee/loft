package com.jeeklee.loft.social.api.event;

import com.jeeklee.loft.shared.support.event.DeliveryContext;
import com.jeeklee.loft.shared.support.event.IntegrationEventListener;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Name/JSON adapter for the synchronous legacy deletion phase. */
@Component("blockAccountDeletionCleanupEvents")
@RequiredArgsConstructor
public class BlockAccountDeletionCleanup {
    private final com.jeeklee.loft.social.application.service.BlockAccountDeletionCleanup blockAccountDeletionCleanup;

    public record User(String userId) {}

    @IntegrationEventListener(
            value = "identity.user-deleted-cleanup",
            after = "notification.user-deleted",
            consumer = "social.blocks-deleted")
    public void onUserDeleted(User event, DeliveryContext context) {
        blockAccountDeletionCleanup.onUserDeleted(event.userId());
    }
}
