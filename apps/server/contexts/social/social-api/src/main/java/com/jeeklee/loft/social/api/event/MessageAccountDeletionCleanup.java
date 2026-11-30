package com.jeeklee.loft.social.api.event;

import com.jeeklee.loft.shared.support.event.DeliveryContext;
import com.jeeklee.loft.shared.support.event.IntegrationEventListener;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Name/JSON adapter for the synchronous legacy deletion phase. */
@Component("messageAccountDeletionCleanupEvents")
@RequiredArgsConstructor
public class MessageAccountDeletionCleanup {
    private final com.jeeklee.loft.social.application.service.MessageAccountDeletionCleanup
            messageAccountDeletionCleanup;

    public record User(String userId) {}

    @IntegrationEventListener(
            value = "identity.user-deleted-cleanup",
            after = "social.blocks-deleted",
            consumer = "social.messages-deleted")
    public void onUserDeleted(User event, DeliveryContext context) {
        messageAccountDeletionCleanup.deleted(event.userId());
    }
}
