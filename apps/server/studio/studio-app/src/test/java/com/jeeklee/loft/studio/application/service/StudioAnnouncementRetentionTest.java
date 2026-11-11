package com.jeeklee.loft.studio.application.service;

import static org.mockito.Mockito.*;

import com.jeeklee.loft.studio.application.repository.*;
import com.jeeklee.loft.studio.domain.model.*;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;

class StudioAnnouncementRetentionTest {
    @Test
    void revisionsFollowActualDeletionOnlyWhileFeatureIsEnabled() {
        for (boolean enabled : List.of(true, false)) {
            var announcements = mock(StudioAnnouncementRepository.class);
            var studios = mock(StudioRepository.class);
            var events = mock(org.springframework.context.ApplicationEventPublisher.class);
            Instant now = Instant.parse("2026-11-11T00:00:00Z");
            Instant cutoff = now.minus(Duration.ofDays(30));
            StudioId id = StudioId.publicStudio(1);
            when(announcements.studiosWithExpiredBefore(cutoff)).thenReturn(List.of(id));
            when(studios.lockById(id)).thenReturn(Optional.of(mock(Studio.class)));
            when(announcements.purgeEndedBefore(id, cutoff)).thenReturn(2);
            new StudioAnnouncementRetention(
                            announcements,
                            studios,
                            Clock.fixed(now, ZoneOffset.UTC),
                            new StudioAnnouncements(enabled),
                            events)
                    .purge();
            verify(announcements).purgeEndedBefore(id, cutoff);
            verify(studios, times(enabled ? 1 : 0)).bumpAnnouncementsRevision(id);
            verify(events, times(enabled ? 1 : 0))
                    .publishEvent(new com.jeeklee.loft.studio.application.event.StudioAnnouncementsChanged(id));
        }
    }

    @Test
    void locksStudioAndUsesInjectedClockMinusThirtyDays() {
        var announcements = mock(StudioAnnouncementRepository.class);
        var studios = mock(StudioRepository.class);
        Instant now = Instant.parse("2026-11-11T00:00:00Z");
        Instant cutoff = now.minus(Duration.ofDays(30));
        StudioId id = StudioId.publicStudio(1);
        when(announcements.studiosWithExpiredBefore(cutoff)).thenReturn(List.of(id));
        when(studios.lockById(id)).thenReturn(Optional.of(mock(Studio.class)));
        new StudioAnnouncementRetention(
                        announcements,
                        studios,
                        Clock.fixed(now, ZoneOffset.UTC),
                        new StudioAnnouncements(true),
                        mock(org.springframework.context.ApplicationEventPublisher.class))
                .purge();
        var order = inOrder(studios, announcements);
        order.verify(studios).lockById(id);
        order.verify(announcements).purgeEndedBefore(id, cutoff);
    }
}
