package com.jeeklee.loft.social.api.event;

import com.jeeklee.loft.shared.support.event.DeliveryContext;
import com.jeeklee.loft.shared.support.event.IntegrationEventListener;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Name/JSON adapter for the synchronous legacy deletion phase. */
@Component("socialAccountDeletionCleanupEvents")
@RequiredArgsConstructor
public class SocialAccountDeletionCleanup {
    private final com.jeeklee.loft.social.application.service.SocialAccountDeletionCleanup socialAccountDeletionCleanup;

    public record User(String userId) {}

    @IntegrationEventListener(
            value = "identity.user-deleted-cleanup",
            after = "social.messages-deleted",
            consumer = "social.account-deleted")
    public void onUserDeleted(User event, DeliveryContext context) {
        socialAccountDeletionCleanup.deleted(event.userId());
    }
}
