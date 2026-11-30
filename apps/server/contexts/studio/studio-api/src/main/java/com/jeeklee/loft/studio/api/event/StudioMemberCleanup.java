package com.jeeklee.loft.studio.api.event;

import com.jeeklee.loft.shared.support.event.DeliveryContext;
import com.jeeklee.loft.shared.support.event.IntegrationEventListener;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Name/JSON adapter for the synchronous legacy deletion phase. */
@Component("studioMemberCleanupEvents")
@RequiredArgsConstructor
public class StudioMemberCleanup {
    private final com.jeeklee.loft.studio.application.service.StudioMemberCleanup studioMemberCleanup;

    public record User(String userId) {}

    @IntegrationEventListener(
            value = "identity.user-deleted-cleanup",
            after = "studio.events-owner-deleted",
            consumer = "studio.member-deleted")
    public void onUserDeleted(User event, DeliveryContext context) {
        studioMemberCleanup.deleted(event.userId());
    }
}
