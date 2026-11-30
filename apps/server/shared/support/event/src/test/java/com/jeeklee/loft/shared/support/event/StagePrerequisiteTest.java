package com.jeeklee.loft.shared.support.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.Mockito.mock;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationContext;

/** The B-path prerequisite is business completion, for both stage start and end, never enqueue success. */
class StagePrerequisiteTest {
    public record Stage(long worldEpoch, long stageVersion) {}

    public static class Consumers {
        final List<String> calls = new CopyOnWriteArrayList<>();
        final CountDownLatch entered = new CountDownLatch(1);
        final CountDownLatch release = new CountDownLatch(1);
        boolean fail;

        @IntegrationEventListener(value = "world.stage-began", consumer = "social.stage-began")
        public void began(Stage stage, DeliveryContext context) {
            presence(stage);
        }

        @IntegrationEventListener(value = "world.stage-ended", consumer = "social.stage-ended")
        public void ended(Stage stage, DeliveryContext context) {
            presence(stage);
        }

        private void presence(Stage stage) {
            entered.countDown();
            try {
                if (!release.await(5, TimeUnit.SECONDS)) throw new IllegalStateException("test barrier timed out");
            } catch (InterruptedException failure) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException(failure);
            }
            if (fail) throw new IllegalStateException("presence failed");
            calls.add("presence" + stage.stageVersion());
        }

        @IntegrationEventListener(
                value = "world.stage-began",
                consumer = "notification.stage-began",
                after = "social.stage-began")
        public void alert(Stage stage, DeliveryContext context) {
            calls.add("notification" + stage.stageVersion());
        }

        @IntegrationEventListener(
                value = "world.stage-ended",
                consumer = "notification.stage-ended",
                after = "social.stage-ended")
        public void stop(Stage stage, DeliveryContext context) {
            calls.add("notification" + stage.stageVersion());
        }
    }

    @Test
    void startAndEndWaitForPresenceCompletionAndKeepTheStageKeyFifo() throws Exception {
        var consumers = new Consumers();
        var best = delivery(consumers);
        try {
            enqueue(best, "world.stage-began", 1);
            assertThat(consumers.entered.await(5, TimeUnit.SECONDS)).isTrue();
            enqueue(best, "world.stage-ended", 2);
            assertThat(consumers.calls).isEmpty();
            consumers.release.countDown();
            await().atMost(Duration.ofSeconds(5)).until(() -> best.queued() == 0);
            assertThat(consumers.calls).containsExactly("presence1", "notification1", "presence2", "notification2");
        } finally {
            consumers.release.countDown();
            best.destroy();
        }
    }

    @Test
    void failedPresenceDropsNotificationAndANewRuntimeDoesNotReplayPastStarts() {
        var consumers = new Consumers();
        consumers.fail = true;
        consumers.release.countDown();
        var best = delivery(consumers);
        try {
            enqueue(best, "world.stage-began", 1);
            await().atMost(Duration.ofSeconds(5)).until(() -> best.queued() == 0);
            assertThat(best.failures()).isEqualTo(1);
            assertThat(best.dropped()).isEqualTo(2);
            assertThat(consumers.calls).isEmpty();
        } finally {
            best.destroy();
        }
        var restarted = new Consumers();
        var next = delivery(restarted);
        try {
            assertThat(next.queued()).isZero();
            assertThat(restarted.calls).isEmpty();
        } finally {
            next.destroy();
        }
    }

    private static BestEffortEvents delivery(Consumers consumers) {
        var registry = new EventRegistry(mock(ApplicationContext.class), new EventJson(new ObjectMapper()));
        registry.register(consumers);
        return new BestEffortEvents(
                registry,
                new EventMetrics(new SimpleMeterRegistry()),
                new EventProperties(null, null, null, null, 1, 1, 8, 1, null, null));
    }

    private static void enqueue(BestEffortEvents events, String name, long version) {
        assertThat(events.enqueue(
                        new EventEnvelope(UUID.randomUUID(), name, 1, Instant.EPOCH, "epoch:room", null),
                        new ObjectMapper().valueToTree(new Stage(1, version))))
                .isTrue();
    }
}
