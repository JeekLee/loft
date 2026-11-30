package com.jeeklee.loft.track.api.event;

import com.jeeklee.loft.shared.support.event.DeliveryContext;
import com.jeeklee.loft.shared.support.event.IntegrationEventListener;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Name/JSON adapter for the synchronous legacy deletion phase. */
@Component("trackAccountDeletionCleanupEvents")
@RequiredArgsConstructor
public class TrackAccountDeletionCleanup {
    private final com.jeeklee.loft.track.application.service.TrackAccountDeletionCleanup trackAccountDeletionCleanup;

    public record User(String userId) {}

    @IntegrationEventListener(
            value = "identity.user-deleted-cleanup",
            after = "studio.member-deleted",
            consumer = "track.user-deleted")
    public void onUserDeleted(User event, DeliveryContext context) {
        trackAccountDeletionCleanup.onUserDeleted(event.userId());
    }
}
