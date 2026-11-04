package com.jeeklee.loft.studio;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.jeeklee.loft.shared.exception.AbstractException;
import com.jeeklee.loft.shared.exception.CommonErrorCode;
import com.jeeklee.loft.shared.exception.ErrorCode;
import com.jeeklee.loft.studio.application.event.FloorAdded;
import com.jeeklee.loft.studio.application.event.StudioAllocated;
import com.jeeklee.loft.studio.application.event.StudioApplicationApproved;
import com.jeeklee.loft.studio.application.event.StudioApplicationRejected;
import com.jeeklee.loft.studio.application.event.StudioApplicationSubmitted;
import com.jeeklee.loft.studio.application.event.StudioLockChanged;
import com.jeeklee.loft.studio.application.event.StudioRenamed;
import com.jeeklee.loft.studio.application.event.StudioReturned;
import com.jeeklee.loft.studio.application.event.StudioRevoked;
import com.jeeklee.loft.studio.application.service.AllocatedStudio;
import com.jeeklee.loft.studio.application.service.PasswordCheck;
import com.jeeklee.loft.studio.application.service.StudioAccessService;
import com.jeeklee.loft.studio.application.service.StudioAllocationService;
import com.jeeklee.loft.studio.application.service.StudioApplicationService;
import com.jeeklee.loft.studio.application.service.StudioNoticeService;
import com.jeeklee.loft.studio.application.service.StudioQueries;
import com.jeeklee.loft.studio.application.service.StudioView;
import com.jeeklee.loft.studio.domain.exception.StudioErrorCode;
import com.jeeklee.loft.studio.domain.model.ApplicationId;
import com.jeeklee.loft.studio.domain.model.FloorNumber;
import com.jeeklee.loft.studio.domain.model.FloorSlot;
import com.jeeklee.loft.studio.domain.model.MemberId;
import com.jeeklee.loft.studio.domain.model.NoticeKind;
import com.jeeklee.loft.studio.domain.model.StudioId;
import com.jeeklee.loft.studio.domain.model.StudioKind;
import com.jeeklee.loft.studio.domain.model.StudioName;
import com.jeeklee.loft.studio.domain.model.StudioNotice;
import com.jeeklee.loft.support.CommittedEventRecorder;
import com.jeeklee.loft.support.IntegrationTest;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The studio use cases against the real schema (Flyway V900 while unmerged): allocation order and floors,
 * concurrency (Review Focus 3), one studio and one application per user, revoke/return, notices, the lock and its
 * password check, and that events reach listeners only after commit (ADR-0003).
 */
@IntegrationTest
@ExtendWith(OutputCaptureExtension.class)
class StudioAllocationServiceIT {

    private static final MemberId ADMIN = member();

    @Autowired
    StudioApplicationService applications;

    @Autowired
    StudioAllocationService allocation;

    @Autowired
    StudioQueries queries;

    @Autowired
    StudioNoticeService notices;

    @Autowired
    StudioAccessService access;

    @Autowired
    CommittedEventRecorder recorder;

    @Autowired
    PlatformTransactionManager transactionManager;

    @Autowired
    JdbcTemplate jdbc;

    @BeforeEach
    void clearEvents() {
        recorder.clear();
    }

    @Test
    void theDirectoryListsThePublicStudiosAndFloorTwo() {
        // The migration's rows themselves are checked on a fresh database by StudioMigrationIT; here they come
        // back after every test through DatabaseCleaner (ruling R21).
        assertThat(queries.floors()).containsExactly(new FloorNumber(2));
        assertThat(queries.directory())
                .extracting(
                        StudioView::studioId,
                        StudioView::kind,
                        StudioView::location,
                        v -> v.name().value())
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple(
                                StudioId.publicStudio(1), StudioKind.PUBLIC, FloorSlot.of(1, 1), "공개 작업실 1"),
                        org.assertj.core.groups.Tuple.tuple(
                                StudioId.publicStudio(2), StudioKind.PUBLIC, FloorSlot.of(1, 2), "공개 작업실 2"));
        assertThat(queries.allocated()).isEmpty();
    }

    @Test
    void fiveApprovalsFillFloorTwoInOrderThenAddFloorThree() {
        List<FloorSlot> locations = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            ApplicationId id = applications.submit(member(), "방 " + i, "");
            recorder.clear();
            locations.add(allocation.approve(id, ADMIN).location());
        }

        assertThat(locations)
                .containsExactly(
                        FloorSlot.of(2, 1),
                        FloorSlot.of(2, 2),
                        FloorSlot.of(2, 3),
                        FloorSlot.of(2, 4),
                        FloorSlot.of(3, 1));
        assertThat(queries.floors()).containsExactly(new FloorNumber(2), new FloorNumber(3));
        // The fifth approval: approved, then the new floor, then the studio on it.
        assertThat(recorder.events())
                .extracting(Object::getClass)
                .containsExactly(StudioApplicationApproved.class, FloorAdded.class, StudioAllocated.class);
        assertThat(recorder.events().get(1)).isEqualTo(new FloorAdded(new FloorNumber(3)));
        assertThat(queries.allocated()).hasSize(5);
        assertThat(queries.directory()).hasSize(7);
    }

    @Test
    void concurrentApprovalsNeverShareASlotOrAddAFloorTwice() throws Exception {
        int count = 9; // floor 2 (4), floor 3 (4), floor 4 (1): two floor additions under contention
        List<ApplicationId> ids = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            ids.add(applications.submit(member(), "동시 " + i, ""));
        }
        CountDownLatch start = new CountDownLatch(1);
        List<Future<AllocatedStudio>> results = new ArrayList<>();
        try (ExecutorService pool = Executors.newFixedThreadPool(count)) {
            for (ApplicationId id : ids) {
                results.add(pool.submit(() -> {
                    start.await();
                    return allocation.approve(id, ADMIN);
                }));
            }
            start.countDown();
            Set<FloorSlot> slots = new HashSet<>();
            for (Future<AllocatedStudio> result : results) {
                slots.add(result.get(60, TimeUnit.SECONDS).location());
            }
            assertThat(slots).hasSize(count);
        }
        assertThat(queries.floors()).containsExactly(new FloorNumber(2), new FloorNumber(3), new FloorNumber(4));
        assertThat(queries.allocated())
                .extracting(StudioView::location)
                .doesNotHaveDuplicates()
                .hasSize(count);
    }

    @Test
    void revokesRacingApprovalsNeverShareASlot() throws Exception {
        // Review Focus 3 ("동시 승인·회수"): floor 2 full, then revokes of two of its studios race four approvals.
        List<StudioId> full = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            full.add(allocation
                    .approve(applications.submit(member(), "꽉 찬 " + i, ""), ADMIN)
                    .studioId());
        }
        List<ApplicationId> waiting = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            waiting.add(applications.submit(member(), "대기 " + i, ""));
        }
        CountDownLatch start = new CountDownLatch(1);
        List<Future<?>> results = new ArrayList<>();
        try (ExecutorService pool = Executors.newFixedThreadPool(6)) {
            for (StudioId studio : full.subList(0, 2)) {
                results.add(pool.submit(() -> {
                    start.await();
                    allocation.revoke(studio, ADMIN, "회수");
                    return null;
                }));
            }
            for (ApplicationId id : waiting) {
                results.add(pool.submit(() -> {
                    start.await();
                    return allocation.approve(id, ADMIN);
                }));
            }
            start.countDown();
            for (Future<?> result : results) {
                result.get(60, TimeUnit.SECONDS);
            }
        }

        List<StudioView> active = queries.allocated();
        assertThat(active).hasSize(6).extracting(StudioView::location).doesNotHaveDuplicates();
        // An approval that ran before a revoke committed saw the slot taken and went up; never more than one new
        // floor for four approvals, and every floor is used from slot 1.
        assertThat(queries.floors()).containsExactly(new FloorNumber(2), new FloorNumber(3));
        assertThat(active).extracting(StudioView::studioId).doesNotContainAnyElementsOf(full.subList(0, 2));
    }

    @Test
    void oneStudioAndOnePendingApplicationPerUser() {
        MemberId user = member();
        ApplicationId id = applications.submit(user, "내 방", "소개");

        assertFails(StudioErrorCode.ALREADY_HAS_STUDIO_OR_APPLICATION, () -> applications.submit(user, "또", ""));
        assertThat(queries.mine(user).pendingApplication()).isNotNull();
        assertThat(queries.pendingApplications()).hasSize(1);

        allocation.approve(id, ADMIN);
        assertFails(StudioErrorCode.ALREADY_HAS_STUDIO_OR_APPLICATION, () -> applications.submit(user, "또", ""));
        assertThat(queries.mine(user).studio()).isNotNull();
        assertThat(queries.mine(user).pendingApplication()).isNull();
        assertThat(queries.pendingApplications()).isEmpty();
        assertFails(StudioErrorCode.INVALID_STATE, () -> allocation.approve(id, ADMIN));
    }

    @Test
    void concurrentSubmitsOfOneUserLeaveOnePendingApplication() throws Exception {
        MemberId user = member();
        CountDownLatch start = new CountDownLatch(1);
        List<Future<?>> results = new ArrayList<>();
        try (ExecutorService pool = Executors.newFixedThreadPool(4)) {
            for (int i = 0; i < 4; i++) {
                int n = i;
                results.add(pool.submit(() -> {
                    start.await();
                    return applications.submit(user, "동시 신청 " + n, "");
                }));
            }
            start.countDown();
            int failures = 0;
            for (Future<?> result : results) {
                try {
                    result.get(60, TimeUnit.SECONDS);
                } catch (java.util.concurrent.ExecutionException e) {
                    assertThat(e.getCause()).isInstanceOf(AbstractException.class);
                    assertThat(((AbstractException) e.getCause()).errorCode())
                            .isEqualTo(StudioErrorCode.ALREADY_HAS_STUDIO_OR_APPLICATION);
                    failures++;
                }
            }
            assertThat(failures).isEqualTo(3);
        }
        assertThat(queries.pendingApplications()).hasSize(1);
    }

    @Test
    void validationCodesComeFromTheUseCases() {
        MemberId user = member();
        assertFails(StudioErrorCode.INVALID_STUDIO_NAME, () -> applications.submit(user, " ", ""));
        assertFails(StudioErrorCode.INVALID_STUDIO_INTRO, () -> applications.submit(user, "ok", "x".repeat(201)));
        ApplicationId id = applications.submit(user, "ok", "");
        assertFails(StudioErrorCode.INVALID_REASON, () -> allocation.reject(id, ADMIN, "  "));
        allocation.approve(id, ADMIN);
        assertFails(StudioErrorCode.INVALID_PASSWORD, () -> allocation.lock(user, "abc"));
        assertFails(StudioErrorCode.INVALID_STUDIO_NAME, () -> allocation.rename(user, "a\nb"));

        MemberId nobody = member();
        assertFails(StudioErrorCode.NOT_STUDIO_OWNER, () -> allocation.returnStudio(nobody));
        assertFails(StudioErrorCode.NOT_STUDIO_OWNER, () -> allocation.rename(nobody, "x"));
        assertFails(StudioErrorCode.NOT_STUDIO_OWNER, () -> allocation.lock(nobody, "abcd"));
        assertFails(StudioErrorCode.NOT_STUDIO_OWNER, () -> allocation.unlock(nobody));
        assertFails(CommonErrorCode.NOT_FOUND, () -> allocation.approve(new ApplicationId(uuid()), ADMIN));
        assertFails(CommonErrorCode.NOT_FOUND, () -> allocation.reject(new ApplicationId(uuid()), ADMIN, "r"));
        assertFails(CommonErrorCode.NOT_FOUND, () -> allocation.revoke(new StudioId(uuid()), ADMIN, "r"));
    }

    @Test
    void revokeAndReturnClearTheLockAndFreeTheSlotForANewStudio() {
        MemberId alice = member();
        MemberId bob = member();
        StudioId aliceStudio =
                allocation.approve(applications.submit(alice, "앨리스", ""), ADMIN).studioId();
        StudioId bobStudio =
                allocation.approve(applications.submit(bob, "밥", ""), ADMIN).studioId();
        allocation.lock(alice, "alice-secret");
        recorder.clear();

        allocation.revoke(aliceStudio, ADMIN, "규칙 위반");

        assertThat(recorder.events()).hasSize(1).first().isInstanceOf(StudioRevoked.class);
        StudioRevoked revoked = (StudioRevoked) recorder.events().getFirst();
        assertThat(revoked.ownerId()).isEqualTo(alice);
        assertThat(revoked.location()).isEqualTo(FloorSlot.of(2, 1));
        assertThat(revoked.reason().value()).isEqualTo("규칙 위반");
        assertThat(queries.mine(alice).studio()).isNull();
        assertThat(jdbc.queryForObject(
                        "select lock_hash is null and status = 'REVOKED' from loft.studio where id = ?",
                        Boolean.class,
                        aliceStudio.value()))
                .isTrue();
        assertThat(access.checkPassword(aliceStudio, member(), "alice-secret"))
                .isInstanceOf(PasswordCheck.NotFound.class);
        assertFails(StudioErrorCode.INVALID_STATE, () -> allocation.revoke(aliceStudio, ADMIN, "again"));
        assertFails(StudioErrorCode.INVALID_STATE, () -> allocation.revoke(StudioId.publicStudio(1), ADMIN, "no"));

        // The freed slot goes to the next approval, as a new studio.
        AllocatedStudio carol = allocation.approve(applications.submit(member(), "캐럴", ""), ADMIN);
        assertThat(carol.location()).isEqualTo(FloorSlot.of(2, 1));
        assertThat(carol.studioId()).isNotEqualTo(aliceStudio);

        recorder.clear();
        allocation.returnStudio(bob);
        assertThat(recorder.events())
                .containsExactly(new StudioReturned(bobStudio, bob, FloorSlot.of(2, 2), name("밥")));
        assertThat(allocation
                        .approve(applications.submit(member(), "데이브", ""), ADMIN)
                        .location())
                .isEqualTo(FloorSlot.of(2, 2));
        // Alice may apply again once her studio is gone.
        assertThat(applications.submit(alice, "다시", "")).isNotNull();
    }

    @Test
    void decisionsLeaveNoticesUntilAcknowledged() {
        MemberId approvedUser = member();
        MemberId rejectedUser = member();
        allocation.approve(applications.submit(approvedUser, "승인", ""), ADMIN);
        ApplicationId rejectedId = applications.submit(rejectedUser, "반려", "");
        recorder.clear();
        allocation.reject(rejectedId, ADMIN, "이름이 부적절해요");

        StudioNotice approvedNotice = notices.notices(approvedUser).getFirst();
        assertThat(approvedNotice.kind()).isEqualTo(NoticeKind.APPROVED);
        assertThat(approvedNotice.location()).isEqualTo(FloorSlot.of(2, 1));
        StudioNotice rejectedNotice = notices.notices(rejectedUser).getFirst();
        assertThat(rejectedNotice.kind()).isEqualTo(NoticeKind.REJECTED);
        assertThat(rejectedNotice.reason().value()).isEqualTo("이름이 부적절해요");
        assertThat(rejectedNotice.studioName().value()).isEqualTo("반려");
        assertThat(recorder.events()).hasSize(1).first().isInstanceOf(StudioApplicationRejected.class);
        assertThat(((StudioApplicationRejected) recorder.events().getFirst()).noticeId())
                .isEqualTo(rejectedNotice.id());
        assertFails(StudioErrorCode.INVALID_STATE, () -> allocation.approve(rejectedId, ADMIN));

        // Someone else's notice is not found; acknowledging hides it and is idempotent.
        assertFails(CommonErrorCode.NOT_FOUND, () -> notices.ackNotice(approvedUser, rejectedNotice.id()));
        notices.ackNotice(rejectedUser, rejectedNotice.id());
        notices.ackNotice(rejectedUser, rejectedNotice.id());
        assertThat(notices.notices(rejectedUser)).isEmpty();
        assertThat(notices.notices(approvedUser)).hasSize(1);
        // A rejected user may apply again.
        assertThat(applications.submit(rejectedUser, "다시", "")).isNotNull();
    }

    @Test
    void renameAndLockPublishTheNewState() {
        MemberId owner = member();
        StudioId studio =
                allocation.approve(applications.submit(owner, "처음", ""), ADMIN).studioId();
        recorder.clear();

        assertThat(allocation.rename(owner, "  새 이름 ").name().value()).isEqualTo("새 이름");
        allocation.rename(owner, "새 이름"); // unchanged: no event
        allocation.lock(owner, "first-pass");
        allocation.lock(owner, "second-pass");
        allocation.unlock(owner);
        allocation.unlock(owner); // already open: no event

        assertThat(recorder.events())
                .containsExactly(
                        new StudioRenamed(studio, FloorSlot.of(2, 1), name("처음"), name("새 이름")),
                        new StudioLockChanged(studio, true, 1),
                        new StudioLockChanged(studio, true, 2),
                        new StudioLockChanged(studio, false, 3));
    }

    @Test
    void theLockPasswordIsStoredHashedAndCheckedButNeverLogged(CapturedOutput output) {
        MemberId owner = member();
        MemberId guest = member();
        StudioId studio = allocation
                .approve(applications.submit(owner, "잠긴 방", ""), ADMIN)
                .studioId();
        // 32 emoji = 128 UTF-8 bytes: past BCrypt's 72-byte input limit.
        String secret = "🎸".repeat(32);
        allocation.lock(owner, secret);

        String stored =
                jdbc.queryForObject("select lock_hash from loft.studio where id = ?", String.class, studio.value());
        assertThat(stored).startsWith("$2").doesNotContain(secret);
        assertThat(access.checkPassword(studio, guest, secret)).isEqualTo(new PasswordCheck.Ok(1));
        assertThat(access.checkPassword(studio, guest, "🎸".repeat(31) + "🎹")).isInstanceOf(PasswordCheck.Wrong.class);
        assertFails(StudioErrorCode.INVALID_PASSWORD, () -> allocation.lock(owner, "x" + "never-logged".repeat(3)));

        allocation.lock(owner, "plain-secret-value");
        assertThat(access.checkPassword(studio, guest, secret)).isInstanceOf(PasswordCheck.Wrong.class);
        assertThat(access.checkPassword(studio, guest, "plain-secret-value")).isEqualTo(new PasswordCheck.Ok(2));
        allocation.unlock(owner);
        assertThat(access.checkPassword(studio, guest, "plain-secret-value"))
                .isInstanceOf(PasswordCheck.NotLocked.class);

        assertThat(output.getAll())
                .doesNotContain(secret)
                .doesNotContain("plain-secret-value")
                .doesNotContain("never-logged");
    }

    @Test
    void eventsReachListenersOnlyAfterCommit() {
        MemberId user = member();
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        tx.executeWithoutResult(status -> {
            applications.submit(user, "되돌림", "");
            assertThat(recorder.events()).as("not before commit").isEmpty();
            status.setRollbackOnly();
        });
        assertThat(recorder.events()).as("rolled back: never").isEmpty();
        assertThat(queries.mine(user).pendingApplication()).isNull();

        ApplicationId id = applications.submit(user, "커밋", "");
        assertThat(recorder.events()).containsExactly(new StudioApplicationSubmitted(id, user, name("커밋")));
    }

    private static StudioName name(String name) {
        return StudioName.of(name);
    }

    private static void assertFails(ErrorCode code, ThrowingCallable call) {
        assertThatThrownBy(call)
                .isInstanceOf(AbstractException.class)
                .extracting(e -> ((AbstractException) e).errorCode())
                .isEqualTo(code);
    }

    private static MemberId member() {
        return new MemberId(uuid());
    }

    private static String uuid() {
        return UUID.randomUUID().toString();
    }
}
