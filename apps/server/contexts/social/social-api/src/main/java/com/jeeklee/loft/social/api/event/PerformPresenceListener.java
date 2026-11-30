package com.jeeklee.loft.social.api.event;

import com.jeeklee.loft.shared.support.event.DeliveryContext;
import com.jeeklee.loft.shared.support.event.IntegrationEventListener;
import com.jeeklee.loft.social.application.service.SocialPresenceService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Completion of the presence attempt releases notification, including logged failures as on the legacy path. */
@Component
@RequiredArgsConstructor
public class PerformPresenceListener {
    private static final System.Logger LOG = System.getLogger(PerformPresenceListener.class.getName());
    private final SocialPresenceService socialPresenceService;

    public record Began(String performerId) {}

    public record Ended(String studioId) {}

    @IntegrationEventListener(value = "world.stage-began", consumer = "social.stage-began")
    public void began(Began event, DeliveryContext context) {
        try {
            socialPresenceService.started(event.performerId());
        } catch (RuntimeException failure) {
            LOG.log(System.Logger.Level.WARNING, "Friend presence eviction failed for a perform start", failure);
        }
    }

    @IntegrationEventListener(value = "world.stage-ended", consumer = "social.stage-ended")
    public void ended(Ended event, DeliveryContext context) {
        try {
            socialPresenceService.ended(event.studioId());
        } catch (RuntimeException failure) {
            LOG.log(System.Logger.Level.WARNING, "Friend presence eviction failed for a perform end", failure);
        }
    }
}
