package com.jeeklee.loft.shared.support.event;

import static org.assertj.core.api.Assertions.*;
import static org.awaitility.Awaitility.await;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.*;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.context.support.StaticApplicationContext;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;

/** Real PostgreSQL locks/transactions; compiled by build, run only via integrationTest. */
@Tag("integration")
class EventStoreIT {
    static final PostgreSQLContainer<?> PG = new PostgreSQLContainer<>("postgres:17");

    static {
        PG.start();
    }

    JdbcTemplate jdbc;
    TransactionTemplate tx;
    EventStore store;
    IntegrationEventPublisher publisher;
    BestEffortEvents best;
    EventRegistry registry;
    Probe probe;
    DataSourceTransactionManager manager;
    final ObjectMapper mapper = new ObjectMapper();

    @BeforeEach
    void setup() throws Exception {
        var dataSource = new DriverManagerDataSource(PG.getJdbcUrl(), PG.getUsername(), PG.getPassword());
        jdbc = new JdbcTemplate(dataSource);
        jdbc.execute("DROP SCHEMA IF EXISTS loft CASCADE");
        jdbc.execute("CREATE SCHEMA loft");
        jdbc.execute(new ClassPathResource("db/migration/V37__integration_event_outbox.sql")
                .getContentAsString(StandardCharsets.UTF_8));
        jdbc.execute(new ClassPathResource("db/migration/V39__integration_event_consumer_groups.sql")
                .getContentAsString(StandardCharsets.UTF_8));
        jdbc.execute(new ClassPathResource("db/migration/V42__integration_event_transaction_metadata.sql")
                .getContentAsString(StandardCharsets.UTF_8));
        jdbc.execute("CREATE TABLE loft.event_test_effect(id uuid PRIMARY KEY)");
        manager = new DataSourceTransactionManager(dataSource);
        tx = new TransactionTemplate(manager);
        var json = new EventJson(mapper);
        registry = new EventRegistry(new StaticApplicationContext(), json);
        probe = new Probe(jdbc);
        registry.register(probe);
        var properties = EventProperties.defaults();
        var metrics = new EventMetrics(new SimpleMeterRegistry());
        store = new EventStore(jdbc, json, registry, properties, metrics, manager);
        store.registerConsumers();
        best = new BestEffortEvents(registry, metrics, properties);
        // Dispatcher deliberately not started: every interleaving is controlled by the test.
        var dispatcher = new EventDispatcher(store, properties, true);
        var target = new IntegrationEventPublisher(store, registry, json, dispatcher, best, metrics);
        var factory = new ProxyFactory(target);
        factory.addAdvice(new TransactionInterceptor(
                (org.springframework.transaction.TransactionManager) manager,
                new AnnotationTransactionAttributeSource()));
        publisher = (IntegrationEventPublisher) factory.getProxy();
    }

    @AfterEach
    void shutdown() {
        best.destroy();
    }

    EventEnvelope event(String key) {
        return new EventEnvelope(UUID.randomUUID(), "test.fact", 1, Instant.now(), key, null);
    }

    void publish(EventEnvelope event) {
        tx.executeWithoutResult(status -> publisher.publish(
                event, mapper.createObjectNode().put("id", event.eventId().toString())));
    }

    public record Fact(String id) {}

    public static class Probe {
        final JdbcTemplate jdbc;
        volatile boolean fail;
        final AtomicInteger calls = new AtomicInteger();
        final List<UUID> deliveredIds = new CopyOnWriteArrayList<>();
        volatile Runnable beforeEffect = () -> {};

        Probe(JdbcTemplate jdbc) {
            this.jdbc = jdbc;
        }

        @IntegrationEventListener(value = "test.fact", consumer = "test.consumer")
        public void handle(Fact fact, DeliveryContext context) {
            calls.incrementAndGet();
            deliveredIds.add(context.eventId());
            beforeEffect.run();
            jdbc.update("INSERT INTO loft.event_test_effect VALUES (?)", UUID.fromString(fact.id()));
            if (fail) throw new IllegalStateException("fixture");
        }

        @IntegrationEventListener(value = "test.group-send", consumer = "test.group-send", group = "test.messages")
        public void groupSend(Fact fact, DeliveryContext context) {
            handle(fact, context);
        }

        @IntegrationEventListener(value = "test.group-read", consumer = "test.group-read", group = "test.messages")
        public void groupRead(Fact fact, DeliveryContext context) {
            handle(fact, context);
        }

        @IntegrationEventListener(value = "test.group-redact", consumer = "test.group-redact", group = "test.messages")
        public void groupRedact(Fact fact, DeliveryContext context) {
            handle(fact, context);
        }

        @IntegrationEventListener(value = "test.other", consumer = "test.other-consumer")
        public void other(Fact fact, DeliveryContext context) {
            handle(fact, context);
        }
    }

    EventEnvelope grouped(String name, String key) {
        return new EventEnvelope(UUID.randomUUID(), name, 1, Instant.now(), key, null);
    }

    @Test
    void crossNameGroupFifoFailureIsolationAndAuditedRedelivery() {
        var send = grouped("test.group-send", "conversation:a");
        var read = grouped("test.group-read", "conversation:a");
        var redact = grouped("test.group-redact", "conversation:a");
        var independent = grouped("test.group-read", "conversation:b");
        publish(send);
        publish(read);
        publish(redact);
        publish(independent);
        var claims = store.claim();
        assertThat(claims)
                .extracting(EventStore.Claim::eventId)
                .containsExactlyInAnyOrder(send.eventId(), independent.eventId());
        var head = claims.stream()
                .filter(c -> c.eventId().equals(send.eventId()))
                .findFirst()
                .orElseThrow();
        var other = claims.stream()
                .filter(c -> c.eventId().equals(independent.eventId()))
                .findFirst()
                .orElseThrow();
        probe.fail = true;
        store.deliver(head);
        jdbc.update(
                "UPDATE loft.integration_event_delivery SET next_attempt_at=now()+interval '1 day' WHERE event_id=?",
                send.eventId());
        assertThat(store.claim()).isEmpty(); // retry head is not due; its successors are not attempted
        assertThat(jdbc.queryForObject(
                        "SELECT sum(attempts) FROM loft.integration_event_delivery WHERE event_id IN (?,?)",
                        Long.class,
                        read.eventId(),
                        redact.eventId()))
                .isZero();
        jdbc.update(
                "UPDATE loft.integration_event_delivery SET attempts=11,next_attempt_at=now() WHERE event_id=?",
                send.eventId());
        var finalAttempt = store.claim().getFirst();
        store.deliver(finalAttempt);
        assertThat(jdbc.queryForObject(
                        "SELECT status FROM loft.integration_event_delivery WHERE event_id=?",
                        String.class,
                        send.eventId()))
                .isEqualTo("FAILED");
        assertThat(store.claim()).isEmpty();
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM loft.integration_event_receipt WHERE event_id=?",
                        Long.class,
                        send.eventId()))
                .isZero();
        probe.fail = false;
        store.deliver(other);
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM loft.event_test_effect WHERE id=?", Long.class, independent.eventId()))
                .isOne();
        store.redeliver(send.eventId(), head.consumer(), "operator", "repaired head");
        var retry = store.claim().getFirst();
        store.deliver(retry);
        store.deliver(retry);
        var next = store.claim();
        assertThat(next).extracting(EventStore.Claim::eventId).containsExactly(read.eventId());
        store.deliver(next.getFirst());
        next = store.claim();
        assertThat(next).extracting(EventStore.Claim::eventId).containsExactly(redact.eventId());
        store.deliver(next.getFirst());
        assertThat(store.claim()).isEmpty();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM loft.integration_event_receipt", Long.class))
                .isEqualTo(4);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM loft.event_test_effect", Long.class))
                .isEqualTo(4);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM loft.integration_event_redelivery", Long.class))
                .isOne();
    }

    @Test
    void mandatoryAndRollbackAreAtomic() {
        var event = event("key");
        assertThatThrownBy(() -> publisher.publish(
                        event,
                        mapper.createObjectNode().put("id", event.eventId().toString())))
                .isInstanceOf(org.springframework.transaction.IllegalTransactionStateException.class);
        tx.executeWithoutResult(status -> {
            jdbc.update("INSERT INTO loft.event_test_effect VALUES (?)", event.eventId());
            publisher.publish(
                    event, mapper.createObjectNode().put("id", event.eventId().toString()));
            status.setRollbackOnly();
        });
        assertThat(jdbc.queryForObject("SELECT count(*) FROM loft.integration_event", Long.class))
                .isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM loft.integration_event_key", Long.class))
                .isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM loft.event_test_effect", Long.class))
                .isZero();
    }

    @Test
    void skipLockedAndLeaseExpiry() throws Exception {
        var first = event(null);
        var second = event(null);
        publish(first);
        publish(second);
        var locked = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(1)) {
            var holder = pool.submit(() -> tx.executeWithoutResult(status -> {
                jdbc.queryForObject(
                        "SELECT event_id FROM loft.integration_event_delivery WHERE event_id=? FOR UPDATE",
                        UUID.class,
                        first.eventId());
                locked.countDown();
                try {
                    release.await(5, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    throw new RuntimeException(e);
                }
            }));
            try {
                assertThat(locked.await(5, TimeUnit.SECONDS)).isTrue();
                assertThat(store.claim()).extracting(EventStore.Claim::eventId).containsExactly(second.eventId());
            } finally {
                release.countDown();
            }
            holder.get(5, TimeUnit.SECONDS);
        }
        jdbc.update(
                "UPDATE loft.integration_event_delivery SET lease_until=now()-interval '1 second' WHERE event_id=?",
                second.eventId());
        var recovered = new java.util.ArrayList<>(store.claim());
        if (recovered.stream().noneMatch(claim -> claim.eventId().equals(second.eventId()))) {
            forceDue(second.eventId());
            recovered.addAll(store.claim());
        }
        assertThat(recovered)
                .extracting(EventStore.Claim::eventId)
                .containsExactlyInAnyOrder(first.eventId(), second.eventId());
    }

    void forceDue(UUID eventId) {
        jdbc.update(
                "UPDATE loft.integration_event_delivery SET next_attempt_at=now() WHERE event_id=? AND status='RETRY'",
                eventId);
    }

    EventStore.Claim reclaim(EventStore.Claim old) {
        jdbc.update(
                "UPDATE loft.integration_event_delivery SET lease_until=now()-interval '1 second' WHERE event_id=? AND lease_token=?",
                old.eventId(),
                old.token());
        var recovered = store.claim();
        if (recovered.isEmpty()) {
            forceDue(old.eventId());
            recovered = store.claim();
        }
        assertThat(recovered).hasSize(1);
        var current = recovered.getFirst();
        assertThat(current.eventId()).isEqualTo(old.eventId());
        assertThat(current.token()).isNotEqualTo(old.token());
        return current;
    }

    EventStore store(PlatformTransactionManager transactionManager, EventProperties properties) {
        return new EventStore(
                jdbc,
                new EventJson(mapper),
                registry,
                properties,
                new EventMetrics(new SimpleMeterRegistry()),
                transactionManager);
    }

    static void awaitLatch(CountDownLatch latch) {
        try {
            if (!latch.await(10, TimeUnit.SECONDS)) throw new AssertionError("Fixture latch timed out");
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
            throw new AssertionError(error);
        }
    }

    @Test
    void liveHandlerPastLeaseExpiryIsNotRecoveredOrRunConcurrently() throws Exception {
        var first = event("live");
        var second = event("live");
        publish(first);
        publish(second);
        var properties = new EventProperties(null, Duration.ofSeconds(2), null, null, 0, 0, 0, 0, null, null);
        var worker = store(manager, properties);
        var claim = worker.claim(1).getFirst();
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        probe.beforeEffect = () -> {
            entered.countDown();
            awaitLatch(release);
        };
        try (var pool = Executors.newSingleThreadExecutor()) {
            var running = pool.submit(() -> worker.deliver(claim));
            try {
                assertThat(entered.await(5, TimeUnit.SECONDS)).isTrue();
                await().atMost(Duration.ofSeconds(5))
                        .until(() -> jdbc.queryForObject(
                                "SELECT clock_timestamp()>lease_until FROM loft.integration_event_delivery WHERE event_id=?",
                                Boolean.class,
                                first.eventId()));
                assertThat(store.claim()).isEmpty();
                assertThat(probe.calls).hasValue(1);
                assertThat(jdbc.queryForObject(
                                "SELECT attempts FROM loft.integration_event_delivery WHERE event_id=?",
                                Integer.class,
                                first.eventId()))
                        .isZero();
            } finally {
                release.countDown();
            }
            running.get(5, TimeUnit.SECONDS);
        }
        probe.beforeEffect = () -> {};
        store.claim().forEach(store::deliver);
        assertThat(probe.deliveredIds).containsExactly(first.eventId(), second.eventId());
    }

    @Test
    void staleTokenCannotCompleteOrRecordFailureAfterReclaim() {
        var event = event("stale");
        publish(event);
        var old = store.claim().getFirst();
        var current = reclaim(old);
        var before = jdbc.queryForMap(
                "SELECT status,attempts,lease_token,next_attempt_at,last_error_code FROM loft.integration_event_delivery WHERE event_id=?",
                event.eventId());
        store.deliver(old);
        org.springframework.test.util.ReflectionTestUtils.invokeMethod(store, "fail", old, "STALE_FAILURE");
        assertThat(jdbc.queryForMap(
                        "SELECT status,attempts,lease_token,next_attempt_at,last_error_code FROM loft.integration_event_delivery WHERE event_id=?",
                        event.eventId()))
                .isEqualTo(before);
        assertThat(probe.calls).hasValue(0);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM loft.integration_event_receipt", Long.class))
                .isZero();
        store.deliver(current);
        org.springframework.test.util.ReflectionTestUtils.invokeMethod(store, "fail", old, "STALE_FAILURE");
        assertThat(jdbc.queryForObject(
                        "SELECT status FROM loft.integration_event_delivery WHERE event_id=?",
                        String.class,
                        event.eventId()))
                .isEqualTo("COMPLETED");
        assertThat(probe.deliveredIds).containsExactly(event.eventId());
    }

    @Test
    void sequenceAllocationWaitsForCommitAndRollbackOfTheEarlierPublisher() throws Exception {
        for (boolean rollback : List.of(false, true)) {
            String key = "commit-order-" + rollback;
            var first = event(key);
            var second = event(key);
            var allocated = new CountDownLatch(1);
            var release = new CountDownLatch(1);
            var contenderStarted = new CountDownLatch(1);
            var contenderAllocated = new CountDownLatch(1);
            var contenderPid = new AtomicInteger();
            try (var pool = Executors.newFixedThreadPool(2)) {
                var a = pool.submit(() -> tx.executeWithoutResult(status -> {
                    publisher.publish(
                            first,
                            mapper.createObjectNode().put("id", first.eventId().toString()));
                    allocated.countDown();
                    awaitLatch(release);
                    if (rollback) status.setRollbackOnly();
                }));
                assertThat(allocated.await(5, TimeUnit.SECONDS)).isTrue();
                var b = pool.submit(() -> tx.executeWithoutResult(status -> {
                    contenderPid.set(jdbc.queryForObject("SELECT pg_backend_pid()", Integer.class));
                    contenderStarted.countDown();
                    publisher.publish(
                            second,
                            mapper.createObjectNode().put("id", second.eventId().toString()));
                    contenderAllocated.countDown();
                }));
                try {
                    assertThat(contenderStarted.await(5, TimeUnit.SECONDS)).isTrue();
                    await().atMost(Duration.ofSeconds(5))
                            .until(() -> jdbc.queryForObject(
                                    "SELECT cardinality(pg_blocking_pids(?))>0", Boolean.class, contenderPid.get()));
                    assertThat(contenderAllocated.getCount()).isEqualTo(1);
                    assertThat(jdbc.queryForObject(
                                    "SELECT count(*) FROM loft.integration_event WHERE ordering_key=?",
                                    Long.class,
                                    key))
                            .isZero();
                } finally {
                    release.countDown();
                }
                a.get(5, TimeUnit.SECONDS);
                b.get(5, TimeUnit.SECONDS);
            }
            assertThat(jdbc.queryForObject(
                            "SELECT key_sequence FROM loft.integration_event WHERE event_id=?",
                            Long.class,
                            second.eventId()))
                    .isEqualTo(rollback ? 1L : 2L);
            assertThat(jdbc.queryForObject(
                            "SELECT count(*) FROM loft.integration_event WHERE event_id=?",
                            Long.class,
                            first.eventId()))
                    .isEqualTo(rollback ? 0L : 1L);
        }
    }

    @Test
    void crashBeforeCommitRollsBackWorkAndReceiptThenRedeliversTheSameEventId() {
        var event = event("crash");
        publish(event);
        var claim = store.claim().getFirst();
        var crash = new CrashAtCommit(manager);
        assertThatThrownBy(() -> store(crash, EventProperties.defaults()).deliver(claim))
                .isInstanceOf(SimulatedProcessCrash.class);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM loft.event_test_effect", Long.class))
                .isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM loft.integration_event_receipt", Long.class))
                .isZero();
        assertThat(jdbc.queryForObject(
                        "SELECT status FROM loft.integration_event_delivery WHERE event_id=?",
                        String.class,
                        event.eventId()))
                .isEqualTo("IN_FLIGHT");
        store.deliver(reclaim(claim));
        assertThat(probe.deliveredIds).containsExactly(event.eventId(), event.eventId());
        assertThat(jdbc.queryForList("SELECT id FROM loft.event_test_effect", UUID.class))
                .containsExactly(event.eventId());
        assertThat(jdbc.queryForList("SELECT event_id FROM loft.integration_event_receipt", UUID.class))
                .containsExactly(event.eventId());
        assertThat(jdbc.queryForObject(
                        "SELECT status FROM loft.integration_event_delivery WHERE event_id=?",
                        String.class,
                        event.eventId()))
                .isEqualTo("COMPLETED");
    }

    @Test
    void committedDeliverySurvivesLostWorkerAcknowledgement() {
        var event = event("committed");
        publish(event);
        var claim = store.claim().getFirst();
        store.deliver(claim);
        // Discard the worker's result as if it died after commit, then attempt recovery and the old task.
        assertThat(store.claim()).isEmpty();
        store.deliver(claim);
        assertThat(probe.deliveredIds).containsExactly(event.eventId());
        assertThat(jdbc.queryForList("SELECT id FROM loft.event_test_effect", UUID.class))
                .containsExactly(event.eventId());
        assertThat(jdbc.queryForList("SELECT event_id FROM loft.integration_event_receipt", UUID.class))
                .containsExactly(event.eventId());
        assertThat(jdbc.queryForObject(
                        "SELECT completed_at IS NOT NULL FROM loft.integration_event WHERE event_id=?",
                        Boolean.class,
                        event.eventId()))
                .isTrue();
    }

    static final class SimulatedProcessCrash extends Error {}

    static final class CrashAtCommit implements PlatformTransactionManager {
        final PlatformTransactionManager delegate;
        final AtomicBoolean armed = new AtomicBoolean(true);

        CrashAtCommit(PlatformTransactionManager delegate) {
            this.delegate = delegate;
        }

        @Override
        public TransactionStatus getTransaction(@org.jspecify.annotations.Nullable TransactionDefinition definition) {
            return delegate.getTransaction(definition);
        }

        @Override
        public void rollback(TransactionStatus status) {
            delegate.rollback(status);
        }

        @Override
        public void commit(TransactionStatus status) {
            if (armed.compareAndSet(true, false)) {
                delegate.rollback(status);
                throw new SimulatedProcessCrash();
            }
            delegate.commit(status);
        }
    }

    @Test
    void concurrentKeySequenceFollowsCommitAndOtherNamesShareSequence() throws Exception {
        var start = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(4)) {
            var futures = java.util.stream.IntStream.range(0, 12)
                    .mapToObj(i -> pool.submit(() -> {
                        try {
                            start.await();
                        } catch (InterruptedException e) {
                            throw new RuntimeException(e);
                        }
                        publish(event("shared"));
                    }))
                    .toList();
            start.countDown();
            for (var future : futures) future.get(10, TimeUnit.SECONDS);
        }
        assertThat(jdbc.queryForList(
                        "SELECT key_sequence FROM loft.integration_event WHERE ordering_key='shared' ORDER BY key_sequence",
                        Long.class))
                .containsExactly(1L, 2L, 3L, 4L, 5L, 6L, 7L, 8L, 9L, 10L, 11L, 12L);
        assertThat(store.claim()).hasSize(1);
        var other = new EventEnvelope(UUID.randomUUID(), "test.other", 1, Instant.now(), "shared", null);
        publish(other);
        assertThat(jdbc.queryForObject(
                        "SELECT key_sequence FROM loft.integration_event WHERE event_id=?",
                        Long.class,
                        other.eventId()))
                .isEqualTo(13);
    }

    @Test
    void failedBlocksKeyOtherKeyProgressesAndRedeliveryIsAudited() {
        var first = event("key");
        var next = event("key");
        var unrelated = event("other");
        publish(first);
        publish(next);
        publish(unrelated);
        jdbc.update("UPDATE loft.integration_event_delivery SET attempts=11 WHERE event_id=?", first.eventId());
        probe.fail = true;
        var claims = store.claim();
        assertThat(claims)
                .extracting(EventStore.Claim::eventId)
                .containsExactlyInAnyOrder(first.eventId(), unrelated.eventId());
        claims.forEach(store::deliver);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM loft.event_test_effect", Long.class))
                .isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM loft.integration_event_receipt", Long.class))
                .isZero();
        assertThat(jdbc.queryForObject(
                        "SELECT status FROM loft.integration_event_delivery WHERE event_id=?",
                        String.class,
                        first.eventId()))
                .isEqualTo("FAILED");
        assertThat(jdbc.queryForObject(
                        "SELECT attempts FROM loft.integration_event_delivery WHERE event_id=?",
                        Integer.class,
                        first.eventId()))
                .isEqualTo(12);
        jdbc.update(
                "UPDATE loft.integration_event_delivery SET next_attempt_at=now() WHERE event_id=?",
                unrelated.eventId());
        probe.fail = false;
        store.claim().forEach(store::deliver);
        assertThat(store.claim()).isEmpty();
        jdbc.update("UPDATE loft.integration_event SET schema_version=2 WHERE event_id=?", first.eventId());
        store.registerConsumers();
        assertThatThrownBy(() -> store.redeliver(first.eventId(), "test.consumer", "fixture", "not repaired yet"))
                .hasMessageContaining("registered handler");
        assertThat(((Number) store.backlog().get("unresolved_consumers")).longValue())
                .isEqualTo(1);
        jdbc.update("UPDATE loft.integration_event SET schema_version=1 WHERE event_id=?", first.eventId());
        store.redeliver(first.eventId(), "test.consumer", "fixture", "retry after repair");
        store.claim().forEach(store::deliver);
        store.claim().forEach(store::deliver);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM loft.event_test_effect", Long.class))
                .isEqualTo(3);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM loft.integration_event_redelivery", Long.class))
                .isEqualTo(1);
    }

    @Test
    void receiptAndHandlerCommitTogetherAndDuplicateSkipsSideEffect() {
        var event = event("key");
        publish(event);
        store.claim().forEach(store::deliver);
        assertThat(probe.calls).hasValue(1);
        jdbc.update(
                "UPDATE loft.integration_event_delivery SET status='RETRY',next_attempt_at=now(),completed_at=NULL WHERE event_id=?",
                event.eventId());
        store.claim().forEach(store::deliver);
        assertThat(probe.calls).hasValue(1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM loft.integration_event_receipt", Long.class))
                .isEqualTo(1);
        assertThat(jdbc.queryForObject(
                        "SELECT completed_at IS NOT NULL FROM loft.integration_event WHERE event_id=?",
                        Boolean.class,
                        event.eventId()))
                .isTrue();
    }

    @Test
    void cleanupOnlyDeletesFullyCompletedAndKeepsReplayReceipts() {
        var complete = event(null);
        var pending = event(null);
        var failed = event(null);
        publish(complete);
        store.claim().forEach(store::deliver);
        publish(pending);
        publish(failed);
        jdbc.update(
                "UPDATE loft.integration_event SET completed_at=now()-interval '8 days' WHERE event_id=?",
                complete.eventId());
        jdbc.update("UPDATE loft.integration_event_delivery SET status='FAILED' WHERE event_id=?", failed.eventId());
        jdbc.update(
                "UPDATE loft.integration_event SET created_at=now()-interval '40 days' WHERE event_id IN (?,?)",
                pending.eventId(),
                failed.eventId());
        jdbc.update("UPDATE loft.integration_event_receipt SET processed_at=now()-interval '31 days'");
        jdbc.update(
                "INSERT INTO loft.integration_event_receipt(consumer_id,event_id,processed_at) VALUES ('test.consumer',?,now()-interval '31 days')",
                failed.eventId());
        store.cleanup();
        assertThat(jdbc.queryForList("SELECT event_id FROM loft.integration_event", UUID.class))
                .containsExactlyInAnyOrder(pending.eventId(), failed.eventId());
        assertThat(jdbc.queryForList("SELECT event_id FROM loft.integration_event_receipt", UUID.class))
                .containsExactly(failed.eventId());
    }

    @Test
    void bestEffortRollbacksNeverEnqueueOrWriteOutbox() throws Exception {
        var event = event(null);
        tx.executeWithoutResult(status -> {
            publisher.publishBestEffort(
                    event, mapper.createObjectNode().put("id", event.eventId().toString()));
            status.setRollbackOnly();
        });
        assertThat(best.queued()).isZero();
        assertThat(probe.calls).hasValue(0);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM loft.integration_event", Long.class))
                .isZero();
    }
}
