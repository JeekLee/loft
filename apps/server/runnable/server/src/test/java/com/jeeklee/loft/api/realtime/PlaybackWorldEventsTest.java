package com.jeeklee.loft.api.realtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jeeklee.loft.playback.api.event.PlaybackWorldEvents;
import com.jeeklee.loft.playback.application.service.PlaybackRealtimeService;
import com.jeeklee.loft.shared.support.event.*;
import com.jeeklee.loft.world.api.event.LegacyAudienceEvents;
import com.jeeklee.loft.world.application.dto.WorldInput;
import com.jeeklee.loft.world.application.port.WorldWireDelivery;
import com.jeeklee.loft.world.application.service.WorldFacade;
import java.time.Clock;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BiConsumer;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationContext;

class PlaybackWorldEventsTest {
    @Test
    void nameAndJsonInputsUseExactlyOneConsumerOnTheOriginalDeliveryThread() {
        var service = mock(PlaybackRealtimeService.class);
        var listener = new PlaybackWorldEvents(service);
        var mapper = new ObjectMapper();
        var registry = new EventRegistry(mock(ApplicationContext.class), new EventJson(mapper));
        registry.register(listener);
        var events = new InProcessIntegrationEvents(registry, mapper, Clock.systemUTC());
        var facade = mock(WorldFacade.class);
        var wire = mock(WorldWireDelivery.class);
        var baseline = new AtomicReference<BiConsumer<String, String>>();
        var occupancy = new AtomicReference<BiConsumer<WorldInput.Space, Boolean>>();
        doAnswer(call -> {
                    baseline.set(call.getArgument(0));
                    return null;
                })
                .when(wire)
                .onBaseline(any());
        doAnswer(call -> {
                    occupancy.set(call.getArgument(0));
                    return null;
                })
                .when(facade)
                .onOccupancy(any());
        when(facade.spaceOf("user")).thenReturn(Optional.of(new WorldInput.Space("public-1")));
        when(wire.fence("socket")).thenReturn(new WorldWireDelivery.Fence(7, 19, "studio:public-1"));
        var thread = new AtomicReference<Thread>();
        doAnswer(call -> {
                    thread.set(Thread.currentThread());
                    return null;
                })
                .when(service)
                .afterBaseline(anyString(), anyString(), anyString(), anyLong(), anyLong());
        new LegacyAudienceEvents(facade, wire, events).afterPropertiesSet();
        baseline.get().accept("user", "socket");
        assertThat(thread.get()).isSameAs(Thread.currentThread());
        verify(service).afterBaseline("user", "socket", "studio:public-1", 7, 19);
        occupancy.get().accept(new WorldInput.Space(null), true);
        verify(service).occupancy(null, true);
        verifyNoMoreInteractions(service);
    }
}
