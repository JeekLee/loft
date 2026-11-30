package com.jeeklee.loft.api.realtime;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jeeklee.loft.shared.support.event.*;
import com.jeeklee.loft.shared.support.realtime.RealtimeOutboundRegistry;
import com.jeeklee.loft.studio.api.event.*;
import com.jeeklee.loft.studio.application.event.StudioAnnouncementsChanged;
import com.jeeklee.loft.studio.application.port.StudioPushDelivery;
import com.jeeklee.loft.studio.domain.model.studio.StudioId;
import com.jeeklee.loft.studio.infrastructure.external.realtime.*;
import com.jeeklee.loft.world.api.internal.WorldAccess;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.StaticApplicationContext;

class StudioPushMigrationTest {
    @Test
    void baseAndNewEncodersProduceIdenticalBytesAcrossCoalescingWindows() {
        var world = mock(WorldAccess.class);
        var clock = mock(Clock.class);
        var now = Instant.parse("2026-11-19T12:00:00Z");
        when(clock.instant()).thenReturn(now);
        var baseAnnouncements = new BaseWorldAnnouncementPusher(world, clock);
        var baseGatherings = new BaseWorldStudioEventPusher(world, clock);
        var oldFrames = new ArrayList<byte[]>();
        doAnswer(call -> {
                    oldFrames.add(call.getArgument(0));
                    return null;
                })
                .when(world)
                .toAll(any());
        var newFrames = new ArrayList<byte[]>();
        StudioPushDelivery delivery = newFrames::add;
        var announcements = new com.jeeklee.loft.studio.api.realtime.WorldAnnouncementPusher(delivery, clock);
        var gatherings = new com.jeeklee.loft.studio.api.realtime.WorldStudioEventPusher(delivery, clock);
        for (int window = 0; window < 3; window++) {
            for (String id : List.of("room", "한글", "room", "later")) {
                baseAnnouncements.changed(new StudioAnnouncementsChanged(new StudioId(id)));
                announcements.changed(id);
            }
            baseGatherings.changed();
            baseGatherings.changed();
            gatherings.changed();
            gatherings.changed();
            baseAnnouncements.flush();
            announcements.flush();
            baseGatherings.flush();
            gatherings.flush();
            when(clock.instant()).thenReturn(now.plusSeconds(window + 1));
        }
        assertThat(newFrames).hasSize(6);
        assertThat(oldFrames).hasSize(6);
        for (int i = 0; i < oldFrames.size(); i++) assertThat(newFrames.get(i)).containsExactly(oldFrames.get(i));
    }

    @Test
    void producerJsonConsumersAndRegistryKeepOnePathAndReachUnjoinedTabs() {
        try (var application = new StaticApplicationContext()) {
            var mapper = new ObjectMapper();
            var registry = new EventRegistry(application, new EventJson(mapper));
            var clock = Clock.fixed(Instant.parse("2026-11-19T12:00:00Z"), ZoneOffset.UTC);
            var outbound = new RealtimeOutboundRegistry();
            var joined = new ArrayList<byte[]>();
            var unjoined = new ArrayList<byte[]>();
            outbound.register("joined", "user", joined::add);
            outbound.register("unjoined", "user", unjoined::add);
            var adapter = new StudioPushDeliveryAdapter(outbound);
            var announcements = new com.jeeklee.loft.studio.api.realtime.WorldAnnouncementPusher(adapter, clock);
            var gatherings = new com.jeeklee.loft.studio.api.realtime.WorldStudioEventPusher(adapter, clock);
            registry.register(new StudioPushEvents(announcements, gatherings));
            var events = new InProcessIntegrationEvents(registry, mapper, clock);
            var legacy = new LegacyAnnouncementEvents(events);
            var producer = new StudioGatheringChanges(events);
            legacy.changed(new StudioAnnouncementsChanged(new StudioId("room")));
            producer.changed();
            assertThat(joined).isEmpty();
            assertThat(unjoined).isEmpty();
            announcements.flush();
            gatherings.flush();
            assertThat(joined).hasSize(2);
            assertThat(unjoined).hasSize(2);
            for (int i = 0; i < 2; i++) assertThat(unjoined.get(i)).containsExactly(joined.get(i));
            assertThat(registry.all()).hasSize(2);
            for (String name : List.of("studio.announcements-changed", "studio.gatherings-changed"))
                assertThat(registry.forEvent(new EventEnvelope(UUID.randomUUID(), name, 1, Instant.EPOCH, null, null)))
                        .hasSize(1);
            outbound.remove("unjoined");
            producer.changed();
            // The same second remains coalesced; no second delivery is introduced by the new route.
            gatherings.flush();
            assertThat(joined).hasSize(2);
        }
    }
}
