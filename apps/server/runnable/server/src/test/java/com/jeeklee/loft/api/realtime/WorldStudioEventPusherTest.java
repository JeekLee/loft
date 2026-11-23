package com.jeeklee.loft.api.realtime;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.jeeklee.loft.api.config.FeatureProperties;
import com.jeeklee.loft.protocol.v1.ServerMessage;
import java.time.*;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class WorldStudioEventPusherTest {
    @Test
    void coalescesAtMostOnceASecondAndIncrementsRevision() {
        var world = mock(WorldRuntime.class);
        var outbound = mock(WorldOutbound.class);
        when(world.outbound()).thenReturn(outbound);
        var clock = mock(Clock.class);
        var now = Instant.parse("2026-11-19T12:00:00Z");
        when(clock.instant()).thenReturn(now);
        var pusher = new WorldStudioEventPusher(world, new FeatureProperties(true, true, true, false, true), clock);
        pusher.changed();
        pusher.changed();
        pusher.flush();
        pusher.changed();
        pusher.flush();
        when(clock.instant()).thenReturn(now.plusMillis(999));
        pusher.flush();
        verify(outbound).toAll(any());
        when(clock.instant()).thenReturn(now.plusSeconds(1));
        pusher.flush();
        pusher.flush();
        var messages = ArgumentCaptor.forClass(ServerMessage.class);
        verify(outbound, times(2)).toAll(messages.capture());
        assertThat(messages.getAllValues())
                .extracting(m -> m.getGatheringsChanged().getRevision())
                .containsExactly(1L, 2L);
        assertThat(messages.getAllValues())
                .allSatisfy(m -> assertThat(m.getSeq()).isZero());
    }

    @Test
    void flagOffNeverQueues() {
        var world = mock(WorldRuntime.class);
        var pusher = new WorldStudioEventPusher(
                world,
                new FeatureProperties(false, false, false, false, false),
                Clock.fixed(Instant.EPOCH, ZoneOffset.UTC));
        pusher.changed();
        pusher.flush();
        verifyNoInteractions(world);
    }
}
