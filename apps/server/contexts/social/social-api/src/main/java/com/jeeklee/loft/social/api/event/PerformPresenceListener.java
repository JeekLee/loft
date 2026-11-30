package com.jeeklee.loft.social.api.event;

import com.jeeklee.loft.shared.support.event.DeliveryContext;
import com.jeeklee.loft.shared.support.event.IntegrationEventListener;
import com.jeeklee.loft.social.application.service.SocialPresenceService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Completion is the notification prerequisite; failures propagate to the best-effort dispatcher. */
@Component
@RequiredArgsConstructor
public class PerformPresenceListener {
    private final SocialPresenceService socialPresenceService;

    public record Began(String performerId) {}

    public record Ended(String studioId) {}

    @IntegrationEventListener(value = "world.stage-began", consumer = "social.stage-began")
    public void began(Began event, DeliveryContext context) {
        socialPresenceService.started(event.performerId());
    }

    @IntegrationEventListener(value = "world.stage-ended", consumer = "social.stage-ended")
    public void ended(Ended event, DeliveryContext context) {
        socialPresenceService.ended(event.studioId());
    }
}
