package com.jeeklee.loft.studio.api.realtime;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.jeeklee.loft.studio.application.port.StudioPushDelivery;
import java.time.*;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class WorldStudioEventPusherTest {
    @Test
    void coalescesAtMostOnceASecondAndIncrementsRevision() {
        var world = mock(StudioPushDelivery.class);
        var clock = mock(Clock.class);
        var now = Instant.parse("2026-11-19T12:00:00Z");
        when(clock.instant()).thenReturn(now);
        var pusher = new WorldStudioEventPusher(world, clock);
        pusher.changed();
        pusher.changed();
        pusher.flush();
        pusher.changed();
        pusher.flush();
        when(clock.instant()).thenReturn(now.plusMillis(999));
        pusher.flush();
        verify(world).toAll(any());
        when(clock.instant()).thenReturn(now.plusSeconds(1));
        pusher.flush();
        pusher.flush();
        var messages = ArgumentCaptor.forClass(byte[].class);
        verify(world, times(2)).toAll(messages.capture());
        assertThat(messages.getAllValues().stream()
                        .map(WorldAnnouncementPusherTest::decode)
                        .toList())
                .extracting(m -> m.getGatheringsChanged().getRevision())
                .containsExactly(1L, 2L);
        assertThat(messages.getAllValues().stream()
                        .map(WorldAnnouncementPusherTest::decode)
                        .toList())
                .allSatisfy(m -> assertThat(m.getSeq()).isZero());
    }
}
