package com.jeeklee.loft.notification;

import static org.assertj.core.api.Assertions.*;
import static org.awaitility.Awaitility.await;
import static org.mockito.Mockito.*;

import com.jeeklee.loft.identity.application.event.UserDeletedEvent;
import com.jeeklee.loft.notification.application.dao.NotificationDao;
import com.jeeklee.loft.notification.application.port.NotificationPusher;
import com.jeeklee.loft.notification.application.service.*;
import com.jeeklee.loft.notification.domain.model.*;
import com.jeeklee.loft.studio.application.event.*;
import com.jeeklee.loft.studio.application.service.*;
import com.jeeklee.loft.studio.domain.model.*;
import com.jeeklee.loft.support.*;
import java.sql.Timestamp;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.locks.ReentrantLock;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.core.Ordered;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

@IntegrationTest
class NotificationIT {
    @Autowired
    StudioApplicationService applications;

    @Autowired
    StudioAllocationService allocation;

    @Autowired
    NotificationWriter writer;

    @Autowired
    NotificationService service;

    @Autowired
    NotificationRetention retention;

    @Autowired
    NotificationChanges changes;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    ApplicationEventPublisher events;

    @Autowired
    PlatformTransactionManager manager;

    @Autowired
    Clock clock;

    @Autowired
    org.springframework.scheduling.annotation.ScheduledAnnotationBeanPostProcessor scheduled;

    @MockitoBean
    NotificationPusher pusher;

    @MockitoSpyBean
    NotificationDao dao;

    private final MemberId admin = new MemberId(UUID.randomUUID().toString());
    private UUID user;

    @BeforeEach
    void setup() {
        user = UUID.randomUUID();
        reset(pusher);
    }

    private TransactionTemplate tx() {
        return new TransactionTemplate(manager);
    }

    private ApplicationId apply(UUID id) {
        return applications.submit(new MemberId(id.toString()), "음악방", "");
    }

    private void create(UUID recipient, String key) {
        writer.create(
                recipient,
                NotificationKind.STUDIO_APPROVED,
                null,
                new NotificationPayload.Studio("음악방", 2, 1, null),
                key);
    }

    @Autowired
    StudioNoticeService studioNotices;

    @Autowired
    CommittedEventRecorder committed;

    @Test
    void legacyAckReadsOnlyOwnedNotificationAfterCommitAndIsIdempotent() {
        allocation.reject(apply(user), admin, "이유");
        var member = new MemberId(user.toString());
        var notice = studioNotices.notices(member).getFirst();
        reset(pusher);
        assertThatThrownBy(() ->
                        studioNotices.ackNotice(new MemberId(UUID.randomUUID().toString()), notice.id()))
                .isInstanceOf(RuntimeException.class);
        assertThat(service.page(user, null, 20).unreadCount()).isEqualTo(1);
        verifyNoInteractions(pusher);
        tx().executeWithoutResult(s -> {
            studioNotices.ackNotice(member, notice.id());
            verifyNoInteractions(pusher);
        });
        assertThat(service.page(user, null, 20).items().getFirst().read()).isTrue();
        verify(pusher)
                .changed(
                        eq(user),
                        argThat(items -> items.size() == 1 && items.getFirst().read()),
                        eq(0L));
        reset(pusher);
        studioNotices.ackNotice(member, notice.id());
        verifyNoInteractions(pusher);
        assertThat(committed.events().stream().filter(StudioNoticeAcknowledged.class::isInstance))
                .hasSize(1);
    }

    @Test
    void concurrentLegacyAcksPublishOnlyOneTransition() throws Exception {
        allocation.reject(apply(user), admin, "이유");
        var member = new MemberId(user.toString());
        var notice = studioNotices.notices(member).getFirst();
        reset(pusher);
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var start = new CountDownLatch(1);
            Callable<Void> ack = () -> {
                start.await();
                studioNotices.ackNotice(member, notice.id());
                return null;
            };
            var first = executor.submit(ack);
            var second = executor.submit(ack);
            start.countDown();
            first.get(10, TimeUnit.SECONDS);
            second.get(10, TimeUnit.SECONDS);
        }
        assertThat(committed.events().stream().filter(StudioNoticeAcknowledged.class::isInstance))
                .hasSize(1);
        verify(pusher, times(1))
                .changed(
                        eq(user),
                        argThat(items -> items.size() == 1 && items.getFirst().read()),
                        eq(0L));
    }

    @Test
    void ackEventsIgnoreForeignRecipientsAndAlreadyReadItems() {
        allocation.reject(apply(user), admin, "이유");
        var member = new MemberId(user.toString());
        var notice = studioNotices.notices(member).getFirst();
        reset(pusher);
        tx().executeWithoutResult(s -> events.publishEvent(
                new StudioNoticeAcknowledged(new MemberId(UUID.randomUUID().toString()), notice.id())));
        assertThat(service.page(user, null, 20).unreadCount()).isEqualTo(1);
        verifyNoInteractions(pusher);
        service.markRead(
                user, List.of(service.page(user, null, 20).items().getFirst().id()));
        reset(pusher);
        studioNotices.ackNotice(member, notice.id());
        verifyNoInteractions(pusher);
    }

    @Test
    void legacyAckRollbackAndMissingNotificationAreHarmless() {
        allocation.reject(apply(user), admin, "이유");
        var member = new MemberId(user.toString());
        var notice = studioNotices.notices(member).getFirst();
        reset(pusher);
        tx().executeWithoutResult(s -> {
            studioNotices.ackNotice(member, notice.id());
            s.setRollbackOnly();
        });
        assertThat(service.page(user, null, 20).unreadCount()).isEqualTo(1);
        assertThat(studioNotices.notices(member)).hasSize(1);
        verifyNoInteractions(pusher);
        jdbc.update("delete from loft.notification where recipient_id=?", user);
        studioNotices.ackNotice(member, notice.id());
        assertThat(studioNotices.notices(member)).isEmpty();
        verifyNoInteractions(pusher);
    }

    @Test
    void approveRejectRevokeInsertOnceAndPushOnlyAfterCommit() {
        var application = apply(user);
        tx().executeWithoutResult(s -> {
            allocation.approve(application, admin);
            verifyNoInteractions(pusher);
        });
        var approved = service.page(user, null, 20);
        assertThat(approved.items()).hasSize(1);
        assertThat(approved.items().getFirst().kind()).isEqualTo(NotificationKind.STUDIO_APPROVED);
        assertThat(approved.items().getFirst().studio().floor()).isEqualTo(2);
        verify(pusher).changed(eq(user), argThat(items -> items.size() == 1), eq(1L));
        reset(pusher);
        String studio = jdbc.queryForObject(
                "select studio_id from loft.studio_application where id=?", String.class, application.value());
        allocation.revoke(new StudioId(studio), admin, "회수 이유");
        verify(pusher)
                .changed(
                        eq(user),
                        argThat(items ->
                                items.size() == 1 && items.getFirst().kind() == NotificationKind.STUDIO_REVOKED),
                        eq(2L));
        reset(pusher);
        UUID rejected = UUID.randomUUID();
        allocation.reject(apply(rejected), admin, "거절 이유");
        assertThat(service.page(rejected, null, 20).items().getFirst().studio().reason())
                .isEqualTo("거절 이유");
        verify(pusher).changed(eq(rejected), argThat(items -> items.size() == 1), eq(1L));
        assertThat(jdbc.queryForObject("select count(*) from loft.notification", Integer.class))
                .isEqualTo(3);
    }

    @Test
    void bothFriendPayloadContractsPersistWithoutSnapshottingNames() {
        UUID actor = UUID.randomUUID();
        tx().executeWithoutResult(s -> {
            writer.create(
                    user,
                    NotificationKind.FRIEND_REQUEST_RECEIVED,
                    actor,
                    new NotificationPayload.FriendRequest(FriendRequestState.PENDING),
                    "friend:received");
            writer.create(
                    user,
                    NotificationKind.FRIEND_REQUEST_ACCEPTED,
                    actor,
                    new NotificationPayload.FriendAccepted(),
                    "friend:accepted");
        });
        var page = service.page(user, null, 20);
        assertThat(page.items()).hasSize(2);
        assertThat(page.items()).allSatisfy(item -> {
            assertThat(UUID.fromString(item.id()).version()).isEqualTo(7);
            assertThat(item.actor().userId()).isEqualTo(actor);
            assertThat(item.actor().displayName()).isNull();
        });
        assertThat(page.items())
                .anyMatch(item ->
                        item.friendRequest() != null && item.friendRequest().state() == FriendRequestState.PENDING);
    }

    @Test
    void rollbackSendsNothingAndInsertFailureRollsBackApproval() {
        var application = apply(user);
        tx().executeWithoutResult(s -> {
            allocation.approve(application, admin);
            s.setRollbackOnly();
        });
        verifyNoInteractions(pusher);
        assertThat(service.page(user, null, 20).items()).isEmpty();
        jdbc.execute(
                "alter table loft.notification add constraint notification_forced_failure check (kind <> 'STUDIO_APPROVED')");
        try {
            assertThatThrownBy(() -> allocation.approve(application, admin)).isInstanceOf(RuntimeException.class);
            assertThat(jdbc.queryForObject(
                            "select status from loft.studio_application where id=?", String.class, application.value()))
                    .isEqualTo("PENDING");
            assertThat(jdbc.queryForObject("select count(*) from loft.studio_notice", Integer.class))
                    .isZero();
            assertThat(jdbc.queryForObject("select count(*) from loft.notification", Integer.class))
                    .isZero();
            verifyNoInteractions(pusher);
        } finally {
            jdbc.execute("alter table loft.notification drop constraint notification_forced_failure");
        }
    }

    @Test
    void repeatedEventsAndMigrationOverlapShareDedupeKey() throws Exception {
        String id = UUID.randomUUID().toString();
        var event = new StudioApplicationRejected(
                new ApplicationId(UUID.randomUUID().toString()),
                new MemberId(user.toString()),
                StudioName.of("음악방"),
                Reason.of("이유"),
                new NoticeId(id));
        tx().executeWithoutResult(s -> {
            events.publishEvent(event);
            events.publishEvent(event);
        });
        assertThat(service.page(user, null, 20).items()).hasSize(1);
        verify(pusher, times(1)).changed(eq(user), argThat(items -> items.size() == 1), eq(1L));
        reset(pusher);
        // Execute the actual migration's INSERT path, including ack and age predicates, on seeded legacy rows.
        String overlap = UUID.randomUUID().toString();
        jdbc.update(
                "insert into loft.studio_notice(id,recipient_id,kind,studio_name,reason,created_at) values (?,?,'REJECTED','old','migration',?)",
                overlap,
                user.toString(),
                Timestamp.from(clock.instant()));
        jdbc.update(
                "insert into loft.studio_notice(id,recipient_id,kind,studio_name,created_at,acked_at) values (?,?,'APPROVED','acked',?,?)",
                UUID.randomUUID().toString(),
                user.toString(),
                Timestamp.from(clock.instant()),
                Timestamp.from(clock.instant()));
        jdbc.update(
                "insert into loft.studio_notice(id,recipient_id,kind,studio_name,created_at) values (?,?,'APPROVED','expired',?)",
                UUID.randomUUID().toString(),
                user.toString(),
                Timestamp.from(clock.instant().minus(Duration.ofDays(31))));
        String sql = new String(
                new org.springframework.core.io.support.PathMatchingResourcePatternResolver()
                        .getResources("classpath*:db/migration/*__notification.sql")[0]
                        .getInputStream()
                        .readAllBytes(),
                java.nio.charset.StandardCharsets.UTF_8);
        tx().executeWithoutResult(s -> {
            jdbc.execute("set local search_path to loft");
            jdbc.execute(sql.substring(sql.indexOf("insert into notification")));
        });
        var migrated = new StudioApplicationRejected(
                event.applicationId(), event.applicantId(), event.name(), event.reason(), new NoticeId(overlap));
        tx().executeWithoutResult(s -> events.publishEvent(migrated));
        assertThat(service.page(user, null, 20).items()).hasSize(2);
        verifyNoInteractions(pusher);
    }

    @Test
    void pushFailureCannotUndoCommittedStorageAndDoesNotLeakTheNextTransaction() {
        doThrow(new IllegalStateException("socket unavailable")).when(pusher).changed(any(), anyList(), anyLong());
        assertThatCode(() -> tx().executeWithoutResult(s -> create(user, "failed-push")))
                .doesNotThrowAnyException();
        assertThat(service.page(user, null, 20).items()).hasSize(1);
        reset(pusher);
        tx().executeWithoutResult(s -> create(user, "next-tx"));
        verify(pusher).changed(eq(user), argThat(items -> items.size() == 1), eq(2L));
    }

    @Test
    void burstCoalescesPerRecipientAndReadPushUpsertsReadItem() {
        UUID second = UUID.randomUUID();
        tx().executeWithoutResult(s -> {
            create(user, "a");
            create(user, "b");
            create(second, "c");
            verifyNoInteractions(pusher);
        });
        verify(pusher, times(1)).changed(eq(user), argThat(items -> items.size() == 2), eq(2L));
        verify(pusher, times(1)).changed(eq(second), argThat(items -> items.size() == 1), eq(1L));
        reset(pusher);
        String own = service.page(user, null, 20).items().getFirst().id();
        String foreign = service.page(second, null, 20).items().getFirst().id();
        assertThat(service.markRead(user, List.of(own, foreign, "unknown")).unreadCount())
                .isEqualTo(1);
        assertThat(service.page(second, null, 20).unreadCount()).isEqualTo(1);
        verify(pusher)
                .changed(
                        eq(user),
                        argThat(items -> items.size() == 1
                                && items.getFirst().id().equals(own)
                                && items.getFirst().read()),
                        eq(1L));
    }

    @Test
    void requiresNewTransactionKeepsItsOwnPushEvenWhenTheOuterTransactionRollsBack() {
        var independent = tx();
        independent.setPropagationBehavior(
                org.springframework.transaction.TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        tx().executeWithoutResult(s -> {
            create(user, "outer-rollback");
            independent.executeWithoutResult(inner -> create(user, "inner-commit"));
            verify(pusher).changed(eq(user), argThat(items -> items.size() == 1), eq(1L));
            s.setRollbackOnly();
        });
        assertThat(service.page(user, null, 20).items()).hasSize(1);
        verifyNoMoreInteractions(pusher);
    }

    @Test
    void partialReadPushesOnlyNewlyReadItemsAndRepeatStillPushesCount() {
        UUID other = UUID.randomUUID();
        tx().executeWithoutResult(s -> {
            create(user, "partial:a");
            create(user, "partial:b");
            create(user, "partial:c");
            create(other, "partial:foreign");
        });
        var ids = service.page(user, null, 20).items().stream()
                .map(NotificationItem::id)
                .toList();
        String foreign = service.page(other, null, 20).items().getFirst().id();
        reset(pusher);
        List<Delivery> delivered = new ArrayList<>();
        doAnswer(call -> {
                    delivered.add(new Delivery(List.copyOf(call.getArgument(1)), call.getArgument(2)));
                    return null;
                })
                .when(pusher)
                .changed(eq(user), anyList(), anyLong());
        var request = List.of(ids.get(0), ids.get(1), foreign, "unknown");
        assertThat(service.markRead(user, request).unreadCount()).isEqualTo(1);
        assertThat(delivered).hasSize(1);
        assertThat(delivered.getFirst().items()).hasSize(2);
        assertThat(delivered.getFirst().items())
                .extracting(NotificationItem::id)
                .containsExactlyInAnyOrder(ids.get(0), ids.get(1));
        assertThat(delivered.getFirst().items()).allMatch(NotificationItem::read);
        assertThat(delivered.getFirst().unreadCount()).isEqualTo(1);
        service.markRead(user, request);
        assertThat(delivered).hasSize(2);
        assertThat(delivered.getLast().items()).isEmpty();
        assertThat(delivered.getLast().unreadCount()).isEqualTo(1);
        assertThat(service.page(other, null, 20).unreadCount()).isEqualTo(1);
    }

    private record Delivery(List<NotificationItem> items, long unreadCount) {}

    @Test
    void committedReadCannotBeOvertakenByAnOlderUnreadSnapshot() throws Exception {
        var delivered = overlapDelivery(
                () -> {
                    String id = service.page(user, null, 20).items().getFirst().id();
                    service.markRead(user, List.of(id));
                },
                0);
        var stored = service.page(user, null, 20);
        assertThat(stored.items().getFirst().read()).isTrue();
        assertThat(delivered.getLast().unreadCount())
                .isEqualTo(stored.unreadCount())
                .isZero();
        assertThat(delivered.getLast().items()).containsExactly(stored.items().getFirst());
    }

    @Test
    void overlappingCreationsCannotDeliverCountsInReverseOrder() throws Exception {
        var delivered = overlapDelivery(() -> create(user, "overlap:second"), 2);
        assertThat(delivered).extracting(Delivery::unreadCount).containsExactly(1L, 2L);
        assertThat(delivered.getLast().unreadCount())
                .isEqualTo(service.page(user, null, 20).unreadCount());
    }

    /** A pauses after all reads but before enqueue; B commits independently while A is paused. */
    private List<Delivery> overlapDelivery(Runnable secondWrite, long secondCount) throws Exception {
        var firstSnapshotRead = new CountDownLatch(1);
        var releaseFirstEnqueue = new CountDownLatch(1);
        var secondCommitted = new CountDownLatch(1);
        var secondDelivered = new CountDownLatch(1);
        var first = new AtomicBoolean(true);
        List<Delivery> delivered = new CopyOnWriteArrayList<>();
        // Pause in the DAO after obtaining A's count, before the pusher is called at all.
        // A lock around only the pusher would still allow B's fresh delivery to overtake this snapshot.
        doAnswer(call -> {
                    long count = (long) call.callRealMethod();
                    if (first.compareAndSet(true, false)) {
                        firstSnapshotRead.countDown();
                        assertThat(releaseFirstEnqueue.await(15, TimeUnit.SECONDS))
                                .isTrue();
                    }
                    return count;
                })
                .when(dao)
                .unreadCount(eq(user), any());
        doAnswer(call -> {
                    List<NotificationItem> items = List.copyOf(call.getArgument(1));
                    long count = call.getArgument(2);
                    delivered.add(new Delivery(items, count));
                    if (count == secondCount) secondDelivered.countDown();
                    return null;
                })
                .when(pusher)
                .changed(eq(user), anyList(), anyLong());
        try (var workers = Executors.newVirtualThreadPerTaskExecutor()) {
            var a = workers.submit(() -> tx().executeWithoutResult(s -> create(user, "overlap:first")));
            try {
                assertThat(firstSnapshotRead.await(10, TimeUnit.SECONDS)).isTrue();
                var b = workers.submit(() -> tx().executeWithoutResult(s -> {
                    secondWrite.run();
                    TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                        @Override
                        public int getOrder() {
                            return Ordered.HIGHEST_PRECEDENCE;
                        }

                        @Override
                        public void afterCommit() {
                            secondCommitted.countDown();
                        }
                    });
                }));
                assertThat(secondCommitted.await(10, TimeUnit.SECONDS))
                        .as("B commits while A's delivery is paused")
                        .isTrue();
                // Release A only after B has attempted serialization (queued), or has
                // overtaken A in an implementation without snapshot serialization.
                @SuppressWarnings("unchecked")
                var locks = (List<ReentrantLock>) ReflectionTestUtils.getField(changes, "deliveryLocks");
                assertThat(locks).isNotNull();
                var recipientLock = locks.get(Math.floorMod(user.hashCode(), locks.size()));
                await().atMost(Duration.ofSeconds(10))
                        .until(() -> recipientLock.hasQueuedThreads() || secondDelivered.getCount() == 0);
                releaseFirstEnqueue.countDown();
                a.get(10, TimeUnit.SECONDS);
                b.get(10, TimeUnit.SECONDS);
            } finally {
                releaseFirstEnqueue.countDown();
            }
        }
        assertThat(delivered).hasSize(2);
        return List.copyOf(delivered);
    }

    @Test
    void paginationUsesTimestampAndIdAndHidesExpiredRows() {
        tx().executeWithoutResult(s -> {
            for (int i = 0; i < 5; i++) create(user, "page:" + i);
        });
        // Equal timestamps exercise the ID tiebreaker, independent of UUID generation order.
        jdbc.update("update loft.notification set created_at=?", Timestamp.from(clock.instant()));
        var first = service.page(user, null, 2);
        var second = service.page(user, first.nextBefore(), 2);
        var third = service.page(user, second.nextBefore(), 2);
        Set<String> ids = new HashSet<>();
        for (var page : List.of(first, second, third))
            for (var item : page.items()) assertThat(ids.add(item.id())).isTrue();
        assertThat(ids).hasSize(5);
        assertThat(third.nextBefore()).isNull();
        jdbc.update(
                "update loft.notification set created_at=? where id=?",
                Timestamp.from(clock.instant().minus(Duration.ofDays(31))),
                first.items().getFirst().id());
        assertThat(service.page(user, null, 50).items()).hasSize(4);
        assertThat(service.page(user, null, 50).unreadCount()).isEqualTo(4);
    }

    @Test
    void accountDeletionCleansOnlyRecipientsInboxAfterCommit() {
        UUID other = UUID.randomUUID();
        tx().executeWithoutResult(s -> {
            create(user, "mine");
            create(other, "other");
        });
        var deleted = new UserDeletedEvent(new com.jeeklee.loft.identity.domain.model.UserId(user.toString()));
        tx().executeWithoutResult(s -> {
            events.publishEvent(deleted);
            s.setRollbackOnly();
        });
        assertThat(service.page(user, null, 20).items()).hasSize(1);
        tx().executeWithoutResult(s -> events.publishEvent(deleted));
        assertThat(service.page(user, null, 20).items()).isEmpty();
        assertThat(service.page(other, null, 20).items()).hasSize(1);
    }

    @Test
    void purgeIsScheduledAndDeletesInBoundedBatches() {
        assertThat(scheduled.getScheduledTasks())
                .anyMatch(task -> task.getTask().getRunnable().toString().contains("NotificationCleanup.purge"));
        jdbc.update(
                "insert into loft.notification(id,recipient_id,kind,payload,dedupe_key,created_at) select md5(i::text),?,'STUDIO_APPROVED','{\"studioName\":\"old\",\"floor\":2,\"slot\":1}'::jsonb,'purge:'||i,? from generate_series(1,501) i",
                user,
                Timestamp.from(clock.instant().minus(Duration.ofDays(31))));
        tx().executeWithoutResult(s -> create(user, "fresh"));
        var result = retention.purge();
        assertThat(result.deleted()).isEqualTo(501);
        assertThat(result.batches()).isEqualTo(2);
        assertThat(service.page(user, null, 20).items()).hasSize(1);
    }
}
