package com.jeeklee.loft.studio.api.event;

import com.jeeklee.loft.shared.support.event.DeliveryContext;
import com.jeeklee.loft.shared.support.event.IntegrationEventListener;
import com.jeeklee.loft.studio.application.port.StudioAnnouncementPushes;
import com.jeeklee.loft.studio.application.port.StudioGatheringPushes;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class StudioPushEvents {
    private final StudioAnnouncementPushes studioAnnouncementPushes;
    private final StudioGatheringPushes studioGatheringPushes;

    public record Announcements(String studioId) {}

    public record Gatherings(boolean changed) {}

    @IntegrationEventListener(value = "studio.announcements-changed", consumer = "studio.announcements-push")
    public void announcements(Announcements event, DeliveryContext context) {
        studioAnnouncementPushes.changed(event.studioId());
    }

    @IntegrationEventListener(value = "studio.gatherings-changed", consumer = "studio.gatherings-push")
    public void gatherings(Gatherings event, DeliveryContext context) {
        studioGatheringPushes.changed();
    }
}
