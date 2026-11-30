package com.jeeklee.loft.api.realtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.Mockito.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jeeklee.loft.notification.api.event.PerformNotificationSource;
import com.jeeklee.loft.notification.application.service.FriendPerformAlerts;
import com.jeeklee.loft.shared.support.event.*;
import com.jeeklee.loft.shared.support.realtime.*;
import com.jeeklee.loft.social.api.event.PerformPresenceListener;
import com.jeeklee.loft.social.application.service.SocialPresenceService;
import com.jeeklee.loft.social.application.service.SocialTransactions;
import com.jeeklee.loft.world.application.dto.StageChange;
import com.jeeklee.loft.world.application.dto.WorldSettings;
import com.jeeklee.loft.world.application.event.StageFact;
import com.jeeklee.loft.world.application.service.WorldStageFacts;
import com.jeeklee.loft.world.domain.model.common.ParticipantId;
import com.jeeklee.loft.world.infrastructure.config.WorldStageEventConfig;
import com.jeeklee.loft.world.infrastructure.external.event.WorldStageEvents;
import com.jeeklee.loft.world.infrastructure.external.realtime.*;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationContext;

/** Exercises the production accepted-stage observer, producer port, JSON adapter and both real consumers. */
class StageFactPrerequisiteTest {
    private static final String SINGER = "0190a000-0000-7000-8000-0000000000ee";
    private static final String ITEM = "0190a000-0000-7000-8000-0000000000dd";

    static class Pipeline implements AutoCloseable {
        final List<String> calls = new CopyOnWriteArrayList<>();
        final List<StageFact> facts = new CopyOnWriteArrayList<>();
        final SocialTransactions social = mock(SocialTransactions.class);
        final FriendPerformAlerts alerts = mock(FriendPerformAlerts.class);
        final BestEffortEvents best;
        final WorldDelivery delivery;

        Pipeline() {
            var mapper = new ObjectMapper().findAndRegisterModules();
            var registry = new EventRegistry(mock(ApplicationContext.class), new EventJson(mapper));
            // Reverse registration deliberately: correctness comes from named prerequisites, never @Order.
            registry.register(new PerformNotificationSource(alerts));
            registry.register(new PerformPresenceListener(new SocialPresenceService(social)));
            // maxAttempts=2 (batchSize=5): stage delivery still makes only one presence attempt.
            best = new BestEffortEvents(
                    registry,
                    new EventMetrics(new SimpleMeterRegistry()),
                    new EventProperties(null, null, null, null, 2, 1, 16, 5, null, null));
            var adapter = new WorldStageEvents(best, mapper, Clock.systemUTC());
            var producer = new WorldStageFacts((name, fact) -> {
                facts.add(fact);
                adapter.publishBestEffort(name, fact);
            });
            delivery = new WorldDelivery(
                    WorldSettings.defaults(), (socket, frame) -> {}, socket -> {}, Runnable::run, 10, 100);
            var wire = new WorldClientDeliveryAdapter(
                    delivery, mock(RealtimeConnections.class), new RealtimeOutboundRegistry());
            new WorldStageEventConfig(wire, producer).afterPropertiesSet();
            doAnswer(call -> {
                        calls.add("presence-start");
                        return null;
                    })
                    .when(social)
                    .performStarted(any());
            doAnswer(call -> {
                        calls.add("presence-end");
                        return null;
                    })
                    .when(social)
                    .performEnded("studio");
            doAnswer(call -> {
                        calls.add("alert-start");
                        return null;
                    })
                    .when(alerts)
                    .started("studio", ITEM, java.util.UUID.fromString(SINGER));
            doAnswer(call -> {
                        calls.add("alert-end");
                        return null;
                    })
                    .when(alerts)
                    .ended(ITEM);
        }

        void change(StageChange.Kind kind) {
            delivery.outbound().stageChanged(new StageChange(kind, "studio", ITEM, new ParticipantId(SINGER)));
        }

        void drain() {
            await().atMost(Duration.ofSeconds(5)).until(() -> best.queued() == 0);
        }

        @Override
        public void close() {
            best.destroy();
        }
    }

    @Test
    void startAndEndWaitForRealPresenceCompletionAndKeepTheStageFifo() throws Exception {
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        try (var pipeline = new Pipeline()) {
            doAnswer(call -> {
                        entered.countDown();
                        assertThat(release.await(5, TimeUnit.SECONDS)).isTrue();
                        pipeline.calls.add("presence-start");
                        return null;
                    })
                    .when(pipeline.social)
                    .performStarted(any());
            try {
                pipeline.change(StageChange.Kind.BEGAN);
                assertThat(entered.await(5, TimeUnit.SECONDS)).isTrue();
                pipeline.change(StageChange.Kind.ENDED);
                assertThat(pipeline.calls).isEmpty();
                verifyNoInteractions(pipeline.alerts);
                release.countDown();
                pipeline.drain();
                assertThat(pipeline.calls)
                        .containsExactly("presence-start", "alert-start", "presence-end", "alert-end");
                assertThat(pipeline.facts).extracting(StageFact::stageVersion).containsExactly(1L, 2L);
                assertThat(pipeline.facts.get(0).worldEpoch())
                        .isEqualTo(pipeline.facts.get(1).worldEpoch());
            } finally {
                release.countDown();
            }
        }
    }

    @Test
    void failedPresenceReleasesNotificationAfterTheAttemptWithoutRetryAndRestartHasNoReplay() throws Exception {
        String epoch;
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        try (var pipeline = new Pipeline()) {
            doAnswer(call -> {
                        entered.countDown();
                        assertThat(release.await(5, TimeUnit.SECONDS)).isTrue();
                        pipeline.calls.add("presence-start-failed");
                        throw new IllegalStateException("presence failed");
                    })
                    .when(pipeline.social)
                    .performStarted(any());
            try {
                pipeline.change(StageChange.Kind.BEGAN);
                assertThat(entered.await(5, TimeUnit.SECONDS)).isTrue();
                pipeline.change(StageChange.Kind.ENDED);
                verifyNoInteractions(pipeline.alerts);
                assertThat(pipeline.calls).isEmpty();
            } finally {
                release.countDown();
            }
            pipeline.drain();
            verify(pipeline.social, times(1)).performStarted(any());
            assertThat(pipeline.calls)
                    .containsExactly("presence-start-failed", "alert-start", "presence-end", "alert-end");
            assertThat(pipeline.best.failures()).isZero();
            assertThat(pipeline.best.dropped()).isZero();
            epoch = pipeline.facts.getFirst().worldEpoch();
        }
        try (var restarted = new Pipeline()) {
            assertThat(restarted.best.queued()).isZero();
            assertThat(restarted.facts).isEmpty();
            verifyNoInteractions(restarted.alerts);
            restarted.change(StageChange.Kind.BEGAN);
            restarted.drain();
            assertThat(restarted.facts.getFirst().worldEpoch()).isNotEqualTo(epoch);
        }
    }

    @Test
    void failedEndPresenceStillDeliversEndAndShutdownDrainsAcceptedTransitions() {
        var pipeline = new Pipeline();
        doAnswer(call -> {
                    pipeline.calls.add("presence-end-failed");
                    throw new IllegalStateException("presence failed");
                })
                .when(pipeline.social)
                .performEnded("studio");
        pipeline.change(StageChange.Kind.ENDED);
        pipeline.close();
        verify(pipeline.social, times(1)).performEnded("studio");
        verify(pipeline.alerts).ended(ITEM);
        assertThat(pipeline.calls).containsExactly("presence-end-failed", "alert-end");
        assertThat(pipeline.best.failures()).isZero();
        assertThat(pipeline.best.dropped()).isZero();
        pipeline.change(StageChange.Kind.BEGAN);
        assertThat(pipeline.best.queued()).isZero();
        verifyNoMoreInteractions(pipeline.alerts);
    }
}
