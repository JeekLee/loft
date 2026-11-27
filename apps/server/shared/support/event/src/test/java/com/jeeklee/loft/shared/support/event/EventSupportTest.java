package com.jeeklee.loft.shared.support.event;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.mock;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jeeklee.loft.shared.support.event.contract.IntegrationEventContracts;
import com.jeeklee.loft.shared.support.event.contract.IntegrationEventContracts.Consumer;
import com.jeeklee.loft.shared.support.event.contract.IntegrationEventContracts.Producer;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationContext;

class EventSupportTest {
    final ObjectMapper mapper = new ObjectMapper();
    final EventJson json = new EventJson(mapper);

    EventRegistry registry() {
        return new EventRegistry(mock(ApplicationContext.class), json);
    }

    EventEnvelope envelope(String key) {
        return new EventEnvelope(UUID.randomUUID(), "test.fact", 1, Instant.now(), key, null);
    }

    public record Fact(long id) {}

    public record Full(long id, String extra) {}

    public record Wrong(String id) {}

    public record NullableFact(
            @org.jspecify.annotations.Nullable Long id) {}

    public record Nested(List<Full> items) {}

    public record NestedSubset(List<Fact> items) {}

    public record NullableItems(List<@org.jspecify.annotations.Nullable Fact> items) {}

    public enum Kind {
        ONE,
        TWO
    }

    public record WithEnum(Kind kind) {}

    public static class Good {
        @IntegrationEventListener(value = "test.fact", consumer = "one")
        public void handle(Fact fact, DeliveryContext context) {}
    }

    public static class Blank {
        @IntegrationEventListener(value = " ", consumer = "blank")
        public void handle(Fact fact, DeliveryContext context) {}
    }

    public static class NonRecord {
        @IntegrationEventListener(value = "test.fact", consumer = "bad")
        public void handle(String fact, DeliveryContext context) {}
    }

    public static class BadReturn {
        @IntegrationEventListener(value = "test.fact", consumer = "bad")
        public boolean handle(Fact fact, DeliveryContext context) {
            return true;
        }
    }

    @SuppressWarnings({"UnusedMethod", "UnusedVariable"}) // Deliberately inaccessible invalid-signature fixture.
    public static class Private {
        @IntegrationEventListener(value = "test.fact", consumer = "bad")
        private void handle(Fact fact, DeliveryContext context) {}
    }

    public static class Cycle {
        @IntegrationEventListener(value = "test.fact", consumer = "a", after = "b")
        public void a(Fact fact, DeliveryContext context) {}

        @IntegrationEventListener(value = "test.fact", consumer = "b", after = "a")
        public void b(Fact fact, DeliveryContext context) {}
    }

    public static class MissingPrerequisite {
        @IntegrationEventListener(value = "test.fact", consumer = "x", after = "missing")
        public void handle(Fact fact, DeliveryContext context) {}
    }

    public static class UnsupportedVersion {
        @IntegrationEventListener(value = "test.fact", consumer = "x", schemaVersion = 0)
        public void handle(Fact fact, DeliveryContext context) {}
    }

    public static class AsyncHandler {
        @org.springframework.scheduling.annotation.Async
        @IntegrationEventListener(value = "test.fact", consumer = "x")
        public void handle(Fact fact, DeliveryContext context) {}
    }

    @Test
    void validatesRegistry() {
        var registry = registry();
        registry.register(new Good());
        assertThat(registry.forEvent(envelope("key"))).hasSize(1);
        assertThatThrownBy(() -> registry.register(new Good())).hasMessageContaining("Duplicate");
        for (Object invalid : List.of(new Blank(), new NonRecord(), new BadReturn(), new Private()))
            assertThatThrownBy(() -> registry().register(invalid)).isInstanceOf(IllegalStateException.class);
        var cyclic = registry();
        cyclic.register(new Cycle());
        assertThatThrownBy(cyclic::ordered).hasMessageContaining("cycle");
        assertThat(registry().ordered()).isEmpty();
        var missing = registry();
        missing.register(new MissingPrerequisite());
        assertThatThrownBy(missing::ordered).hasMessageContaining("Unresolved");
        assertThatThrownBy(() -> registry().register(new UnsupportedVersion())).hasMessageContaining("Invalid");
        assertThatThrownBy(() -> registry().register(new AsyncHandler())).hasMessageContaining("Invalid");
    }

    @Test
    void subsetAndNegativeJson() throws Exception {
        assertThat(json.decode(mapper.readTree("{\"id\":42,\"extra\":\"ignored\"}"), Fact.class))
                .isEqualTo(new Fact(42));
        for (String input :
                List.of("{}", "{\"id\":null}", "{\"id\":9223372036854775808}", "{\"id\":1.5}", "{\"id\":\"42\"}"))
            assertThatThrownBy(() -> json.decode(mapper.readTree(input), Fact.class))
                    .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> json.decode(mapper.readTree("{\"kind\":\"THREE\"}"), WithEnum.class))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(json.decode(mapper.readTree("{}"), NullableFact.class)).isEqualTo(new NullableFact(null));
        assertThatThrownBy(() -> json.decode(mapper.readTree("{\"items\":[{}]}"), NestedSubset.class))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(json.decode(mapper.readTree("{\"items\":[null]}"), NullableItems.class))
                .isEqualTo(new NullableItems(java.util.Arrays.asList((Fact) null)));
        assertThatThrownBy(() -> json.decode(mapper.readTree("{\"items\":[null]}"), NestedSubset.class))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> json.decode(mapper.readTree("{\"kind\":0}"), WithEnum.class))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> json.decode(mapper.readTree("{\"id\":42}"), Wrong.class))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void contractCheckerUsesNestedTypesAndSamples() {
        var producers = List.of(new Producer("test.fact", 1, Full.class, new Full(42, "more")));
        IntegrationEventContracts.check(mapper, producers, List.of(new Consumer("test.fact", 1, Fact.class)));
        assertThatThrownBy(() -> IntegrationEventContracts.check(
                        mapper, producers, List.of(new Consumer("test.fact", 1, Wrong.class))))
                .hasMessageContaining("Type mismatch");
        assertThatThrownBy(() -> IntegrationEventContracts.check(
                        mapper, producers, List.of(new Consumer("test.fact", 2, Fact.class))))
                .hasMessageContaining("Missing producer");
        IntegrationEventContracts.check(
                mapper,
                List.of(new Producer("nested", 1, Nested.class, new Nested(List.of(new Full(7, "more"))))),
                List.of(new Consumer("nested", 1, NestedSubset.class)));
        assertThatThrownBy(() -> IntegrationEventContracts.check(
                        mapper,
                        List.of(new Producer("nullable", 1, NullableFact.class, new NullableFact(null))),
                        List.of(new Consumer("nullable", 1, Fact.class))))
                .hasMessageContaining("Nullable");
    }

    @Test
    void exponentialBackoffIsCappedAndJittered() {
        var backoff = new EventBackoff(EventProperties.defaults());
        assertThat(backoff.ceiling(1).toMillis()).isEqualTo(1000);
        assertThat(backoff.ceiling(2).toMillis()).isEqualTo(2000);
        assertThat(backoff.ceiling(9).toMillis()).isEqualTo(256000);
        assertThat(backoff.ceiling(12).toMillis()).isEqualTo(300000);
        for (int i = 1; i <= 12; i++)
            assertThat(backoff.delay(i)).isBetween(java.time.Duration.ZERO, backoff.ceiling(i));
    }

    @Test
    void multiKeyPublishingSortsAndRejectsDescendingAcquisition() {
        var registry = registry();
        registry.register(new Good());
        var store = mock(EventStore.class);
        var publisher = new IntegrationEventPublisher(
                store,
                registry,
                json,
                mock(EventDispatcher.class),
                mock(BestEffortEvents.class),
                mock(EventMetrics.class));
        org.springframework.transaction.support.TransactionSynchronizationManager.initSynchronization();
        org.springframework.transaction.support.TransactionSynchronizationManager.setActualTransactionActive(true);
        try {
            var payload = mapper.valueToTree(new Fact(1));
            publisher.publishAll(List.of(
                    new IntegrationEventPublisher.Event(envelope("z"), payload),
                    new IntegrationEventPublisher.Event(envelope("a"), payload)));
            var captured = org.mockito.ArgumentCaptor.forClass(EventEnvelope.class);
            org.mockito.Mockito.verify(store, org.mockito.Mockito.times(2))
                    .insert(
                            captured.capture(),
                            org.mockito.ArgumentMatchers.any(),
                            org.mockito.ArgumentMatchers.anyList());
            assertThat(captured.getAllValues())
                    .extracting(EventEnvelope::orderingKey)
                    .containsExactly("a", "z");
            assertThatThrownBy(() -> publisher.publish(envelope("b"), payload)).hasMessageContaining("ascending");
        } finally {
            for (var callback :
                    org.springframework.transaction.support.TransactionSynchronizationManager.getSynchronizations())
                callback.afterCompletion(
                        org.springframework.transaction.support.TransactionSynchronization.STATUS_ROLLED_BACK);
            org.springframework.transaction.support.TransactionSynchronizationManager.clear();
        }
    }

    @Test
    void bestEffortKeepsKeyFifoAndWaitsForPrerequisite() throws Exception {
        var registry = registry();
        var ordered = new Ordered();
        registry.register(ordered);
        var best =
                new BestEffortEvents(registry, new EventMetrics(new SimpleMeterRegistry()), EventProperties.defaults());
        try {
            best.enqueue(envelope("same"), mapper.valueToTree(new Fact(1)));
            best.enqueue(envelope("same"), mapper.valueToTree(new Fact(2)));
            assertThat(ordered.done.await(5, TimeUnit.SECONDS)).isTrue();
            assertThat(ordered.calls).containsExactly("presence1", "notification1", "presence2", "notification2");
        } finally {
            best.destroy();
        }
    }

    public static class Ordered {
        final List<String> calls = new CopyOnWriteArrayList<>();
        final CountDownLatch done = new CountDownLatch(2);

        @IntegrationEventListener(value = "test.fact", consumer = "notification", after = "presence")
        public void notify(Fact fact, DeliveryContext context) {
            calls.add("notification" + fact.id());
            done.countDown();
        }

        @IntegrationEventListener(value = "test.fact", consumer = "presence")
        public void presence(Fact fact, DeliveryContext context) {
            calls.add("presence" + fact.id());
        }
    }

    @Test
    void prerequisiteFailureDropsDependentAndBoundIsGlobal() throws Exception {
        var registry = registry();
        var blocked = new Blocking();
        registry.register(blocked);
        var properties = new EventProperties(null, null, null, null, 1, 1, 1, 1, null, null);
        var best = new BestEffortEvents(registry, new EventMetrics(new SimpleMeterRegistry()), properties);
        try {
            best.enqueue(envelope("same"), mapper.valueToTree(new Fact(1)));
            assertThat(blocked.started.await(5, TimeUnit.SECONDS)).isTrue();
            assertThat(best.enqueue(envelope("same"), mapper.valueToTree(new Fact(2))))
                    .isFalse();
            blocked.release.countDown();
            long limit = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
            while (best.queued() > 0 && System.nanoTime() < limit) Thread.sleep(5);
            assertThat(best.queued()).isZero();
            assertThat(best.dropped()).isGreaterThanOrEqualTo(3);
            assertThat(best.failures()).isEqualTo(1);
            assertThat(blocked.called).isFalse();
        } finally {
            blocked.release.countDown();
            best.destroy();
        }
    }

    @Test
    void readinessDistinguishesPoisonFromPollerFailure() {
        var store = mock(EventStore.class);
        var dispatcher = mock(EventDispatcher.class);
        var best = mock(BestEffortEvents.class);
        org.mockito.Mockito.when(dispatcher.enabled()).thenReturn(true);
        org.mockito.Mockito.when(store.backlog())
                .thenReturn(java.util.Map.of("failed", 1L, "unresolved_consumers", 0L, "oldest_pending_seconds", 10L));
        var health = new EventHealth(store, dispatcher, best);
        assertThat(health.health().getStatus()).isEqualTo(org.springframework.boot.actuate.health.Status.DOWN);
        org.mockito.Mockito.when(dispatcher.lastSuccess()).thenReturn(Instant.now());
        assertThat(health.health().getStatus().getCode()).isEqualTo("DEGRADED");
        assertThat(new EventReadiness(health).health().getStatus())
                .isEqualTo(org.springframework.boot.actuate.health.Status.UP);
        org.mockito.Mockito.when(dispatcher.databaseError()).thenReturn(true);
        assertThat(new EventReadiness(health).health().getStatus())
                .isEqualTo(org.springframework.boot.actuate.health.Status.DOWN);
    }

    public static class Blocking {
        final CountDownLatch started = new CountDownLatch(1), release = new CountDownLatch(1);
        volatile boolean called;

        @IntegrationEventListener(value = "test.fact", consumer = "presence")
        public void presence(Fact fact, DeliveryContext context) throws InterruptedException {
            started.countDown();
            release.await();
            throw new IllegalStateException("fixture");
        }

        @IntegrationEventListener(value = "test.fact", consumer = "notification", after = "presence")
        public void notify(Fact fact, DeliveryContext context) {
            called = true;
        }
    }
}
