package com.jeeklee.loft.api.realtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;

import com.jeeklee.loft.playback.application.event.PerformEnded;
import com.jeeklee.loft.playback.application.event.PerformStarted;
import com.jeeklee.loft.playback.domain.model.channel.ItemId;
import com.jeeklee.loft.playback.domain.model.common.MemberId;
import com.jeeklee.loft.social.application.service.SocialService;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.context.event.EventListener;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;

/**
 * Final review serverB m1: the presence eviction runs first on the perform-event thread; a failing eviction must not
 * abort the multicast, or the alert listeners (start and end) never run for that event.
 */
class PerformFriendPresenceTest {
    static final List<Object> alerts = new CopyOnWriteArrayList<>();

    @Configuration
    @Import(PerformFriendPresence.class)
    static class Wiring {
        @Bean
        SocialService social() {
            SocialService social = mock(SocialService.class);
            doThrow(new IllegalStateException("eviction broke")).when(social).performStarted(any());
            doThrow(new IllegalStateException("eviction broke")).when(social).performEnded(any());
            return social;
        }

        @Bean
        AlertRecorder alertRecorder() {
            return new AlertRecorder();
        }
    }

    /** Stands in for the notification consumer, which runs after the eviction. */
    static class AlertRecorder {
        @EventListener
        @Order(Ordered.LOWEST_PRECEDENCE)
        public void started(PerformStarted e) {
            alerts.add(e);
        }

        @EventListener
        @Order(Ordered.LOWEST_PRECEDENCE)
        public void ended(PerformEnded e) {
            alerts.add(e);
        }
    }

    @Test
    void aThrowingEvictionStillLetsTheAlertRun() {
        alerts.clear();
        var item = new ItemId("0190a000-0000-7000-8000-0000000000dd");
        var started =
                new PerformStarted("studio", item, new MemberId("0190a000-0000-7000-8000-0000000000ee"), Instant.EPOCH);
        var ended = new PerformEnded("studio", item, Instant.EPOCH);
        try (var context = new AnnotationConfigApplicationContext(Wiring.class)) {
            context.publishEvent(started);
            context.publishEvent(ended);
        }
        assertThat(alerts).containsExactly(started, ended);
    }
}
