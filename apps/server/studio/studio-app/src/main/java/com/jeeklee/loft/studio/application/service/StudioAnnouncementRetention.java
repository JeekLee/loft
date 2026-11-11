package com.jeeklee.loft.studio.application.service;

import com.jeeklee.loft.studio.application.repository.*;
import java.time.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Purge takes the same studio locks as edits, so an edit cannot resurrect a concurrently removed row. */
@Service
public class StudioAnnouncementRetention {
    private final StudioAnnouncementRepository announcements;
    private final StudioRepository studios;
    private final Clock clock;
    private final StudioAnnouncements feature;
    private final org.springframework.context.ApplicationEventPublisher events;

    public StudioAnnouncementRetention(
            StudioAnnouncementRepository announcements,
            StudioRepository studios,
            Clock clock,
            StudioAnnouncements feature,
            org.springframework.context.ApplicationEventPublisher events) {
        this.announcements = announcements;
        this.studios = studios;
        this.clock = clock;
        this.feature = feature;
        this.events = events;
    }

    @Transactional
    public void purge() {
        Instant cutoff = clock.instant().minus(Duration.ofDays(30));
        for (var studio : announcements.studiosWithExpiredBefore(cutoff)) {
            if (studios.lockById(studio).isPresent()
                    && announcements.purgeEndedBefore(studio, cutoff) > 0
                    && feature.enabled()) {
                studios.bumpAnnouncementsRevision(studio);
                events.publishEvent(new com.jeeklee.loft.studio.application.event.StudioAnnouncementsChanged(studio));
            }
        }
    }
}
