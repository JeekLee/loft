package dev.jeeklee.loft.archfixture.studio.domain;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;

/** Violation: a {@code @Service} domain service may use the stereotype only, not other Spring types. */
@Service
public class StudioPublishingPolicy {
    private final ApplicationEventPublisher publisher;

    public StudioPublishingPolicy(ApplicationEventPublisher publisher) {
        this.publisher = publisher;
    }

    public void announce(StudioId studioId) {
        publisher.publishEvent(studioId);
    }
}
