package com.jeeklee.loft.notification.infrastructure.repository;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jeeklee.loft.notification.api.event.BusinessNotificationEvents;
import com.jeeklee.loft.notification.application.dao.NotificationDao;
import com.jeeklee.loft.notification.application.port.*;
import com.jeeklee.loft.notification.application.repository.NotificationPreferenceRepository;
import com.jeeklee.loft.notification.application.service.*;
import com.jeeklee.loft.notification.infrastructure.mapper.NotificationEntityMapper;
import com.jeeklee.loft.notification.infrastructure.repository.jpa.JpaNotificationRepository;
import com.jeeklee.loft.shared.support.concurrency.PgAdvisoryLocks;
import com.jeeklee.loft.shared.support.event.*;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.sql.DriverManager;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.*;
import org.springframework.context.support.StaticApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.orm.jpa.*;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;

/** Isolated PostgreSQL unit slice for the two review schedules; no integrationTest/e2e task or full app. */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class NotificationLogicalBoundaryTest {
    final PostgreSQLContainer<?> pg = new PostgreSQLContainer<>("postgres:17");
    final UUID a = new UUID(0, 1), b = new UUID(0, 2);
    final Instant t = Instant.parse("2026-11-29T00:00:00Z");
    final ObjectMapper mapper = new ObjectMapper().findAndRegisterModules();
    final List<Push> pushes = new ArrayList<>();
    LocalContainerEntityManagerFactoryBean factory;
    JdbcTemplate jdbc;
    TransactionTemplate tx;
    NotificationRepositoryImpl repository;
    NotificationDeliveryStateImpl state;
    NotificationChanges changes;
    BusinessNotifications business;
    FriendPerformAlerts alerts;
    EventStore store;
    EventRegistry registry;
    Clock clock;

    record Push(List<String> ids, long unread, List<Boolean> read) {}

    @BeforeAll
    void database() {
        pg.start();
        var ds = new DriverManagerDataSource(pg.getJdbcUrl(), pg.getUsername(), pg.getPassword());
        Flyway.configure()
                .dataSource(ds)
                .schemas("loft")
                .defaultSchema("loft")
                .load()
                .migrate();
        jdbc = new JdbcTemplate(ds);
        factory = new LocalContainerEntityManagerFactoryBean();
        factory.setDataSource(ds);
        factory.setPackagesToScan("com.jeeklee.loft.notification.infrastructure.entity");
        factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
        factory.setJpaPropertyMap(Map.of("hibernate.default_schema", "loft", "hibernate.hbm2ddl.auto", "none"));
        factory.afterPropertiesSet();
        var manager = new JpaTransactionManager(Objects.requireNonNull(factory.getObject()));
        tx = new TransactionTemplate(manager);
        var em = SharedEntityManagerCreator.createSharedEntityManager(factory.getObject());
        var locks = new PgAdvisoryLocks(em);
        repository = new NotificationRepositoryImpl(
                mock(JpaNotificationRepository.class), em, new NotificationEntityMapper(mapper));
        state = new NotificationDeliveryStateImpl(em, locks);
    }

    @AfterAll
    void close() {
        if (factory != null) factory.destroy();
        pg.close();
    }

    @BeforeEach
    void wire() {
        jdbc.execute(
                "TRUNCATE loft.integration_event,loft.integration_event_delivery,loft.integration_event_consumer,loft.integration_event_key,loft.integration_event_receipt,loft.integration_event_redelivery,loft.notification,loft.notification_deleted_user,loft.notification_redacted_message,loft.social_friendships CASCADE");
        pushes.clear();
        clock = Clock.fixed(t, ZoneOffset.UTC);
        var delivery = mock(NotificationChangesTransactions.class);
        doAnswer(call -> {
                    UUID user = call.getArgument(0);
                    Collection<String> ids = call.getArgument(1);
                    List<Boolean> read = ids.stream()
                            .map(id -> jdbc.queryForObject(
                                    "SELECT read_at IS NOT NULL FROM loft.notification WHERE id=?", Boolean.class, id))
                            .toList();
                    long unread = jdbc.queryForObject(
                            "SELECT count(*) FROM loft.notification WHERE recipient_id=? AND read_at IS NULL",
                            Long.class,
                            user);
                    pushes.add(new Push(List.copyOf(ids), unread, read));
                    return null;
                })
                .when(delivery)
                .deliver(any(), any());
        changes = new NotificationChanges(delivery);
        var friends = new NotificationFriends() {
            @Override
            public Set<UUID> friendsOf(UUID user) {
                return friendshipStartedAt(a, b).isPresent() ? Set.of(user.equals(a) ? b : a) : Set.of();
            }

            @Override
            public boolean blockedEitherWay(UUID first, UUID second) {
                return false;
            }

            @Override
            public Optional<Instant> friendshipStartedAt(UUID first, UUID second) {
                return jdbc
                        .query(
                                "SELECT created_at FROM loft.social_friendships WHERE user_low=? AND user_high=?",
                                (r, n) -> r.getTimestamp(1).toInstant(),
                                a,
                                b)
                        .stream()
                        .findFirst();
            }
        };
        var prefs = mock(NotificationPreferenceRepository.class);
        when(prefs.friendPerform(any())).thenReturn(true);
        var writer = new NotificationWriter(repository, changes, clock);
        alerts = new FriendPerformAlerts(
                repository,
                prefs,
                writer,
                changes,
                (owner, studio) -> Optional.of(new PerformStudios.Place(1, 1)),
                friends,
                (user, studio) -> false,
                state,
                clock);
        business =
                new BusinessNotifications(writer, new MessageNotifications(repository, changes, clock), alerts, state);
        registry = new EventRegistry(new StaticApplicationContext(), new EventJson(mapper));
        registry.register(new BusinessNotificationEvents(business));
        var manager = new JpaTransactionManager(Objects.requireNonNull(factory.getObject()));
        store = new EventStore(
                jdbc,
                new EventJson(mapper),
                registry,
                EventProperties.defaults(),
                new EventMetrics(new SimpleMeterRegistry()),
                manager);
        store.registerConsumers();
    }

    UUID send(String id, Instant at) {
        var event = new EventEnvelope(UUID.randomUUID(), "social.message-sent", 1, at, "conversation:c", null);
        var payload = mapper.valueToTree(new BusinessNotificationEvents.Sent(id, "c", a, b, id, at));
        tx.executeWithoutResult(s -> store.insert(event, payload, registry.forEvent(event)));
        return event.eventId();
    }

    EventStore.Claim deliverNext(UUID expected) {
        var claims = store.claim();
        assertThat(claims)
                .singleElement()
                .satisfies(c -> assertThat(c.eventId()).isEqualTo(expected));
        var claim = claims.getFirst();
        store.deliver(claim);
        assertThat(jdbc.queryForObject(
                        "SELECT status FROM loft.integration_event_delivery WHERE event_id=?", String.class, expected))
                .isEqualTo("COMPLETED");
        return claim;
    }

    void read(String id, Instant at) {
        var dao = mock(NotificationDao.class);
        when(dao.unreadCount(any(), any()))
                .thenAnswer(call -> jdbc.queryForObject(
                        "SELECT count(*) FROM loft.notification WHERE recipient_id=? AND read_at IS NULL",
                        Long.class,
                        b));
        var reads = new NotificationTransactions(
                repository, dao, mock(NotificationViews.class), changes, state, Clock.fixed(at, ZoneOffset.UTC));
        tx.executeWithoutResult(
                s -> assertThat(reads.markRead(b, List.of(id)).unreadCount()).isZero());
    }

    @Test
    void committedSendBeforeExplicitReadMergesReadRowAndDuplicateClaimDoesNotPushOrCountAgain() {
        deliverNext(send("m1", t));
        String id = jdbc.queryForObject("SELECT id FROM loft.notification", String.class);
        UUID delayed = send("m2", t.plusSeconds(1));
        read(id, t.plusSeconds(2));
        assertThat(jdbc.queryForObject(
                        "SELECT pg_visible_in_snapshot(e.producer_xid,n.read_snapshot) FROM loft.integration_event e CROSS JOIN loft.notification n WHERE e.event_id=? AND n.id=?",
                        Boolean.class,
                        delayed,
                        id))
                .isTrue();
        pushes.clear();
        var claim = deliverNext(delayed);
        store.deliver(claim);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM loft.notification", Integer.class))
                .isOne();
        assertThat(jdbc.queryForObject(
                        "SELECT (payload->>'count')::int FROM loft.notification WHERE id=?", Integer.class, id))
                .isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT read_at FROM loft.notification WHERE id=?", java.sql.Timestamp.class, id)
                        .toInstant())
                .isEqualTo(t.plusSeconds(2));
        assertThat(pushes).containsExactly(new Push(List.of(id), 0, List.of(true)));
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM loft.integration_event_receipt WHERE event_id=?", Integer.class, delayed))
                .isOne();
    }

    @Test
    void publicationBeforeReadButProducerCommitAfterCompletedReadMatchesBaseUnreadBoundary() throws Exception {
        deliverNext(send("m1", t));
        String id = jdbc.queryForObject("SELECT id FROM loft.notification", String.class);
        var event = new EventEnvelope(
                UUID.randomUUID(), "social.message-sent", 1, t.plusSeconds(1), "conversation:c", null);
        var payload =
                mapper.valueToTree(new BusinessNotificationEvents.Sent("m2", "c", a, b, "second", t.plusSeconds(1)));
        try (var executor = Executors.newSingleThreadExecutor()) {
            tx.executeWithoutResult(s -> {
                store.insert(event, payload, registry.forEvent(event)); // publish T1, producer deliberately stays open
                try {
                    executor.submit(() -> read(id, t.plusSeconds(2))).get(10, TimeUnit.SECONDS);
                } catch (Exception e) {
                    throw new AssertionError(e);
                }
                // The original BEFORE_COMMIT implementation now finds no unread aggregate either.
                assertThat(repository.lockUnreadMessage(b, a)).isEmpty();
                // The future completed: explicit read T2 committed before producer commit T3, with no sleep.
            });
        }
        assertThat(jdbc.queryForObject(
                        "SELECT pg_visible_in_snapshot(e.producer_xid,n.read_snapshot) FROM loft.integration_event e CROSS JOIN loft.notification n WHERE e.event_id=? AND n.id=?",
                        Boolean.class,
                        event.eventId(),
                        id))
                .isFalse();
        pushes.clear();
        var claim = deliverNext(event.eventId());
        store.deliver(claim);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM loft.notification", Integer.class))
                .isEqualTo(2);
        assertThat(jdbc.queryForObject(
                        "SELECT (payload->>'count')::int FROM loft.notification WHERE id=?", Integer.class, id))
                .isOne();
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM loft.notification WHERE read_at IS NULL AND (payload->>'count')::int=1",
                        Integer.class))
                .isOne();
        assertThat(pushes).singleElement().satisfies(push -> {
            assertThat(push.ids()).doesNotContain(id);
            assertThat(push.unread()).isOne();
            assertThat(push.read()).containsExactly(false);
        });
    }

    @Test
    void uncommittedConversationReadCannotBackdateAnExplicitReadThatFinishedFirst() throws Exception {
        deliverNext(send("m1", t));
        String id = jdbc.queryForObject("SELECT id FROM loft.notification", String.class);
        var event = new EventEnvelope(
                UUID.randomUUID(), "social.conversation-read", 1, t.plusSeconds(1), "conversation:c", null);
        var payload = mapper.valueToTree(new BusinessNotificationEvents.Read(b, a, true));
        try (var executor = Executors.newSingleThreadExecutor()) {
            tx.executeWithoutResult(s -> {
                store.insert(event, payload, registry.forEvent(event));
                try {
                    executor.submit(() -> read(id, t.plusSeconds(2))).get(10, TimeUnit.SECONDS);
                } catch (Exception e) {
                    throw new AssertionError(e);
                }
            });
        }
        String snapshot =
                jdbc.queryForObject("SELECT read_snapshot::text FROM loft.notification WHERE id=?", String.class, id);
        pushes.clear();
        deliverNext(event.eventId());
        assertThat(jdbc.queryForObject("SELECT read_at FROM loft.notification WHERE id=?", java.sql.Timestamp.class, id)
                        .toInstant())
                .isEqualTo(t.plusSeconds(2));
        assertThat(jdbc.queryForObject(
                        "SELECT read_snapshot::text FROM loft.notification WHERE id=?", String.class, id))
                .isEqualTo(snapshot);
        assertThat(pushes).isEmpty();
    }

    @Test
    void olderReadSqlCapturesItsOwnSnapshotAndXid8MetadataIsUnsignedText() {
        deliverNext(send("m1", t));
        UUID pending = send("m2", t.plusSeconds(1));
        String id = jdbc.queryForObject("SELECT id FROM loft.notification", String.class);
        String reader = tx.execute(s -> {
            String xid = jdbc.queryForObject("SELECT pg_current_xact_id()::text", String.class);
            jdbc.update(
                    "UPDATE loft.notification SET read_at=? WHERE id=?", java.sql.Timestamp.from(t.plusSeconds(2)), id);
            assertThat(jdbc.queryForObject("SELECT read_xid::text FROM loft.notification WHERE id=?", String.class, id))
                    .isEqualTo(xid);
            return xid;
        });
        assertThat(jdbc.queryForObject("SELECT read_xid::text FROM loft.notification WHERE id=?", String.class, id))
                .isEqualTo(reader);
        assertThat(jdbc.queryForObject(
                        "SELECT pg_typeof(producer_xid)::text FROM loft.integration_event WHERE event_id=?",
                        String.class,
                        pending))
                .isEqualTo("xid8");
        assertThat(jdbc.queryForObject("SELECT cast('18446744073709551615' as xid8)::text", String.class))
                .isEqualTo("18446744073709551615");
        deliverNext(pending);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM loft.notification", Integer.class))
                .isOne();
        assertThat(jdbc.queryForObject(
                        "SELECT read_at IS NOT NULL AND (payload->>'count')::int=2 FROM loft.notification",
                        Boolean.class))
                .isTrue();
    }

    @Test
    void migrationRequiresDrainingLegacyFactsInsteadOfInventingTheirProducerTransactions() {
        for (boolean metadataAlreadyAvailable : List.of(false, true)) {
            String database =
                    "notification_legacy_" + UUID.randomUUID().toString().replace("-", "");
            jdbc.execute("CREATE DATABASE " + database);
            String url = pg.getJdbcUrl().replace("/" + pg.getDatabaseName(), "/" + database);
            var ds = new DriverManagerDataSource(url, pg.getUsername(), pg.getPassword());
            Flyway.configure()
                    .dataSource(ds)
                    .schemas("loft")
                    .defaultSchema("loft")
                    .target(metadataAlreadyAvailable ? "42" : "41")
                    .load()
                    .migrate();
            var old = new JdbcTemplate(ds);
            UUID event = UUID.randomUUID();
            old.update(
                    "INSERT INTO loft.integration_event_consumer(consumer_id,event_name) VALUES ('notification.message-sent','social.message-sent')");
            old.update(
                    "INSERT INTO loft.integration_event(event_id,name,schema_version,payload,occurred_at) VALUES (?,'social.message-sent',1,'{}',now())",
                    event);
            old.update(
                    "INSERT INTO loft.integration_event_delivery(event_id,consumer_id,status) VALUES (?,'notification.message-sent','PENDING')",
                    event);
            assertThatThrownBy(() -> Flyway.configure()
                            .dataSource(ds)
                            .schemas("loft")
                            .defaultSchema("loft")
                            .load()
                            .migrate())
                    .hasStackTraceContaining("Drain legacy notification message/read deliveries");
            assertThat(old.queryForObject(
                            "SELECT producer_xid IS NULL FROM loft.integration_event WHERE event_id=?",
                            Boolean.class,
                            event))
                    .isEqualTo(!metadataAlreadyAvailable);
            assertThat(old.queryForObject(
                            "SELECT status FROM loft.integration_event_delivery WHERE event_id=?", String.class, event))
                    .isEqualTo("PENDING");
        }
    }

    @Test
    void deliveryFifoDoesNotLetAfterReadSendOvertakeDelayedBeforeReadSend() {
        deliverNext(send("m1", t));
        String id = jdbc.queryForObject("SELECT id FROM loft.notification", String.class);
        UUID beforeRead = send("m2", t.plusSeconds(1));
        read(id, t.plusSeconds(2));
        UUID afterRead = send("m3", t.plusSeconds(3));
        // Both are pending, but only the earlier named/key sequence may be claimed.
        deliverNext(beforeRead);
        deliverNext(afterRead);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM loft.notification", Integer.class))
                .isEqualTo(2);
        assertThat(jdbc.queryForObject(
                        "SELECT (payload->>'count')::int FROM loft.notification WHERE id=?", Integer.class, id))
                .isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM loft.notification WHERE read_at IS NULL", Integer.class))
                .isOne();
    }

    @Test
    void ordinaryUnreadCollapseAndNonPerformInsertsRetainTheirPreviousBehavior() {
        deliverNext(send("m1", t));
        deliverNext(send("m2", t.plusSeconds(1)));
        assertThat(jdbc.queryForObject("SELECT (payload->>'count')::int FROM loft.notification", Integer.class))
                .isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT read_at IS NULL FROM loft.notification", Boolean.class))
                .isTrue();
        tx.executeWithoutResult(s -> {
            business.approved("application", b, "studio", 1, 2, t);
            business.request(a, b, t, t);
        });
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM loft.notification WHERE kind<>'MESSAGE_RECEIVED' AND perform_friendship_started_at IS NULL",
                        Integer.class))
                .isEqualTo(2);
    }

    @Test
    void earlierConversationReadCanRestoreItsBoundaryAfterADirectIdReadOvertookDelivery() {
        deliverNext(send("m1", t));
        String id = jdbc.queryForObject("SELECT id FROM loft.notification", String.class);
        var event = new EventEnvelope(
                UUID.randomUUID(), "social.conversation-read", 1, t.plusSeconds(1), "conversation:c", null);
        var payload = mapper.valueToTree(new BusinessNotificationEvents.Read(b, a, true));
        tx.executeWithoutResult(s -> store.insert(event, payload, registry.forEvent(event)));
        UUID next = send("m2", t.plusSeconds(2));
        read(id, t.plusSeconds(3));
        deliverNext(event.eventId());
        deliverNext(next);
        assertThat(jdbc.queryForObject("SELECT read_at FROM loft.notification WHERE id=?", java.sql.Timestamp.class, id)
                        .toInstant())
                .isEqualTo(t.plusSeconds(1));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM loft.notification", Integer.class))
                .isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM loft.notification WHERE read_at IS NULL", Integer.class))
                .isOne();
    }

    @Test
    void stageInsertedAgainstUncommittedUnfriendMatchesBaseEndAndEmitsEndedPush() throws Exception {
        jdbc.update(
                "INSERT INTO loft.social_friendships VALUES (?,?,?)", a, b, java.sql.Timestamp.from(t.minusSeconds(1)));
        try (var social = DriverManager.getConnection(pg.getJdbcUrl(), pg.getUsername(), pg.getPassword())) {
            social.setAutoCommit(false);
            social.createStatement().executeUpdate("DELETE FROM loft.social_friendships");
            Instant occurredAt;
            try (var r = social.createStatement().executeQuery("SELECT clock_timestamp()")) {
                r.next();
                occurredAt = r.getTimestamp(1).toInstant();
            }
            tx.executeWithoutResult(s -> alerts.started("studio", "item", b));
            assertThat(jdbc.queryForObject(
                            "SELECT perform_changed_at>? FROM loft.notification",
                            Boolean.class,
                            java.sql.Timestamp.from(occurredAt)))
                    .isTrue();
            // The review's base BEFORE_COMMIT predicate ends the same already-committed stage.
            var savepoint = social.setSavepoint();
            assertThat(
                            social.createStatement()
                                    .executeUpdate(
                                            "UPDATE loft.notification SET payload=jsonb_set(payload,'{live}','false') WHERE kind='FRIEND_PERFORM_STARTED' AND payload->>'live'='true'"))
                    .isOne();
            social.rollback(savepoint);
            social.commit();
            pushes.clear();
            tx.executeWithoutResult(s -> business.friendshipEnded(a, b, occurredAt));
            assertThat(jdbc.queryForObject("SELECT payload->>'live' FROM loft.notification", String.class))
                    .isEqualTo("false");
            assertThat(pushes).hasSize(1);
            pushes.clear();
            tx.executeWithoutResult(s -> business.friendshipEnded(a, b, occurredAt));
            assertThat(pushes).isEmpty();
        }
    }

    @Test
    void delayedEndPreservesRepointedStageOfGenuinelyRenewedFriendshipAndEndsOldGenerations() {
        Instant old = t.minusSeconds(1), renewed = t.plusSeconds(1);
        jdbc.update("INSERT INTO loft.social_friendships VALUES (?,?,?)", a, b, java.sql.Timestamp.from(old));
        tx.executeWithoutResult(s -> alerts.started("studio", "old-item", b));
        String id = jdbc.queryForObject("SELECT id FROM loft.notification", String.class);
        pushes.clear();
        tx.executeWithoutResult(s -> alerts.started("studio", "old-item", b));
        assertThat(pushes).isEmpty(); // duplicate start in the same relationship stays silent
        jdbc.update("DELETE FROM loft.social_friendships");
        jdbc.update("INSERT INTO loft.social_friendships VALUES (?,?,?)", a, b, java.sql.Timestamp.from(renewed));
        // A genuine renewed start can have identical public studio/item/live fields. It must still retag.
        tx.executeWithoutResult(s -> alerts.started("studio", "old-item", b));
        pushes.clear();
        tx.executeWithoutResult(s -> business.friendshipEnded(a, b, t));
        assertThat(jdbc.queryForObject("SELECT payload->>'live' FROM loft.notification", String.class))
                .isEqualTo("true");
        assertThat(jdbc.queryForObject(
                                "SELECT perform_friendship_started_at FROM loft.notification", java.sql.Timestamp.class)
                        .toInstant())
                .isEqualTo(renewed);
        assertThat(pushes).isEmpty();
        tx.executeWithoutResult(s -> alerts.started("studio", "new-item", b));
        pushes.clear();
        tx.executeWithoutResult(s -> business.friendshipEnded(a, b, t));
        assertThat(jdbc.queryForObject("SELECT id FROM loft.notification", String.class))
                .isEqualTo(id);
        assertThat(jdbc.queryForObject("SELECT payload->>'live' FROM loft.notification", String.class))
                .isEqualTo("true");
        assertThat(jdbc.queryForObject("SELECT payload->>'itemId' FROM loft.notification", String.class))
                .isEqualTo("new-item");
        assertThat(jdbc.queryForObject(
                                "SELECT perform_friendship_started_at FROM loft.notification", java.sql.Timestamp.class)
                        .toInstant())
                .isEqualTo(renewed);
        assertThat(pushes).isEmpty();
        jdbc.update(
                "UPDATE loft.notification SET created_at=? WHERE id=?",
                java.sql.Timestamp.from(t.minus(Duration.ofHours(1))),
                id);
        tx.executeWithoutResult(s -> alerts.started("studio", "another-item", b));
        // The old generation may also have retained rows outside the throttle window.
        jdbc.update(
                "UPDATE loft.notification SET perform_friendship_started_at=? WHERE id=?",
                java.sql.Timestamp.from(old),
                id);
        tx.executeWithoutResult(s -> business.friendshipEnded(a, b, t));
        assertThat(jdbc.queryForObject("SELECT payload->>'live' FROM loft.notification WHERE id=?", String.class, id))
                .isEqualTo("false");
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM loft.notification WHERE payload->>'live'='true'", Integer.class))
                .isOne();
    }
}
