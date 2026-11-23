package com.jeeklee.loft.studio;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;

import com.jeeklee.loft.identity.application.repository.UserRepository;
import com.jeeklee.loft.identity.application.service.AccountService;
import com.jeeklee.loft.identity.domain.model.user.UserId;
import com.jeeklee.loft.studio.application.port.StudioMembers;
import com.jeeklee.loft.studio.application.repository.StudioRegularsRepository;
import com.jeeklee.loft.studio.application.service.StudioAllocationService;
import com.jeeklee.loft.studio.application.service.StudioApplicationService;
import com.jeeklee.loft.studio.application.service.StudioRegularsService;
import com.jeeklee.loft.studio.domain.model.common.MemberId;
import com.jeeklee.loft.studio.domain.model.studio.StudioId;
import com.jeeklee.loft.support.IntegrationTest;
import com.jeeklee.loft.support.LoftHttp;
import java.util.Collection;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

@org.junit.jupiter.api.extension.ExtendWith(org.springframework.boot.test.system.OutputCaptureExtension.class)
@IntegrationTest
@ActiveProfiles("e2e")
@TestPropertySource(properties = "loft.identity.admin-bootstrap.email=owner@example.com")
class StudioRegularDeletionRaceIT {
    @LocalServerPort
    int port;

    @Autowired
    UserRepository users;

    @Autowired
    AccountService accounts;

    @Autowired
    StudioRegularsService regulars;

    @Autowired
    StudioApplicationService applications;

    @Autowired
    StudioAllocationService allocation;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    org.springframework.transaction.PlatformTransactionManager transactionManager;

    @MockitoSpyBean
    StudioRegularsRepository repository;

    @MockitoSpyBean
    StudioMembers members;

    @MockitoSpyBean
    com.jeeklee.loft.studio.application.service.StudioBanService bans;

    @Autowired
    com.jeeklee.loft.world.application.port.StudioBans banPort;

    LoftHttp http;
    MemberId owner;
    MemberId victim;
    MemberId other;
    StudioId studio;

    @BeforeEach
    void allocate() {
        http = new LoftHttp(port);
        MemberId admin = login("owner@example.com", "사장님");
        owner = login("race-owner@example.com", "경쟁주인");
        victim = login("race-victim@example.com", "경쟁손님");
        other = login("race-other@example.com", "다른손님");
        studio =
                allocation.approve(applications.submit(owner, "경쟁방", ""), admin).studioId();
    }

    @Test
    void cleanupCommitsAfterOwnerReadWithoutBeingRestoredByAnUnrelatedAdd() throws Exception {
        regulars.add(owner, null, victim.value());
        var read = new CountDownLatch(1);
        var resume = new CountDownLatch(1);
        var armed = new AtomicBoolean(true);
        doAnswer(invocation -> {
                    Object snapshot = invocation.callRealMethod();
                    if (armed.compareAndSet(true, false)) {
                        read.countDown();
                        await(resume);
                    }
                    return snapshot;
                })
                .when(repository)
                .lock(studio);
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var add = executor.submit(() -> regulars.add(owner, null, other.value()));
            try {
                await(read);
                accounts.delete(new UserId(victim.value())); // Includes committed AFTER_COMMIT cleanup.
                assertThat(rows(victim)).isZero();
            } finally {
                resume.countDown();
            }
            add.get(10, TimeUnit.SECONDS);
        }
        assertThat(rows(victim)).isZero();
        assertThat(regulars.isRegular(studio, victim)).isFalse();
        assertThat(regulars.isRegular(studio, other)).isTrue();
    }

    @Test
    void deletionAfterLookupLeavesAtMostAnInertRowThatDoesNotUseTheCapAndIsPurged() throws Exception {
        var lookedUp = new CountDownLatch(1);
        var resume = new CountDownLatch(1);
        var armed = new AtomicBoolean(true);
        doAnswer(invocation -> {
                    Object snapshot = invocation.callRealMethod();
                    Collection<MemberId> ids = invocation.getArgument(0);
                    if (ids.contains(victim) && armed.compareAndSet(true, false)) {
                        lookedUp.countDown();
                        await(resume);
                    }
                    return snapshot;
                })
                .when(members)
                .namesOf(any());
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var add = executor.submit(() -> regulars.add(owner, null, victim.value()));
            try {
                await(lookedUp);
                accounts.delete(new UserId(victim.value()));
                assertThat(rows(victim)).isZero();
            } finally {
                resume.countDown();
            }
            add.get(10, TimeUnit.SECONDS);
        }
        assertThat(regulars.isRegular(studio, victim)).isFalse();
        assertThat(regulars.regularsOf(studio)).isEmpty();
        // Forty-nine real accounts plus the inert row must still leave one available slot.
        for (int n = 0; n < 49; n++) {
            var member = login("cap-race-" + n + "@example.com", "단골" + n);
            jdbc.update(
                    "insert into loft.studio_regular(studio_id,member_id,added_at) values (?,?::uuid,now())",
                    studio.value(),
                    member.value());
        }
        assertThat(regulars.add(owner, null, other.value())).hasSize(50);
        assertThat(rows(victim)).isZero();
        assertThat(jdbc.queryForObject(
                        "select count(*) from loft.studio_regular where studio_id=?", Integer.class, studio.value()))
                .isEqualTo(50);
    }

    @Test
    void banPersistenceFailureKeepsIdsAndExceptionInDiagnostics(
            org.springframework.boot.test.system.CapturedOutput output) {
        doThrow(new IllegalStateException("database unavailable for logging test"))
                .when(bans)
                .ban(studio, victim, 10);
        assertThatThrownBy(() -> banPort.ban(
                                studio.value(),
                                new com.jeeklee.loft.world.domain.model.common.ParticipantId(victim.value()),
                                10)
                        .toCompletableFuture()
                        .join())
                .hasRootCauseMessage("database unavailable for logging test");
        assertThat(output.getAll()).contains(studio.value(), victim.value(), "database unavailable for logging test");
    }

    @MockitoSpyBean
    com.jeeklee.loft.studio.application.repository.StudioBanRepository banRepository;

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {false, true})
    void endDeletesRegularsAndBans(boolean revoke) {
        regulars.add(owner, null, victim.value());
        bans.ban(studio, victim, 10);
        if (revoke) allocation.revoke(studio, other, "회수");
        else allocation.returnStudio(owner);
        assertThat(rows(victim)).isZero();
        assertThat(banRows()).isZero();
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {false, true})
    void dispatchedBanCompletingAfterEndCannotResurrectRows(boolean revoke) throws Exception {
        var dispatched = new CountDownLatch(1);
        var resume = new CountDownLatch(1);
        doAnswer(invocation -> {
                    dispatched.countDown();
                    await(resume);
                    return invocation.callRealMethod();
                })
                .when(banRepository)
                .upsert(org.mockito.ArgumentMatchers.eq(studio), org.mockito.ArgumentMatchers.eq(victim), any());
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var pending = executor.submit(() -> bans.ban(studio, victim, 10));
            try {
                await(dispatched);
                if (revoke) allocation.revoke(studio, other, "회수");
                else allocation.returnStudio(owner);
            } finally {
                resume.countDown();
            }
            pending.get(10, TimeUnit.SECONDS);
        }
        assertThat(banRows()).isZero();
    }

    @Test
    void endWaitsForAnInFlightRegularWriteThenDeletesIt() throws Exception {
        var locked = new CountDownLatch(1);
        var resume = new CountDownLatch(1);
        doAnswer(invocation -> {
                    Object result = invocation.callRealMethod();
                    locked.countDown();
                    await(resume);
                    return result;
                })
                .when(repository)
                .lock(studio);
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var add = executor.submit(() -> regulars.add(owner, null, victim.value()));
            await(locked);
            var end = executor.submit(() -> allocation.returnStudio(owner));
            resume.countDown();
            add.get(10, TimeUnit.SECONDS);
            end.get(10, TimeUnit.SECONDS);
        }
        assertThat(rows(victim)).isZero();
    }

    private int banRows() {
        return jdbc.queryForObject(
                "select count(*) from loft.studio_ban where studio_id=?", Integer.class, studio.value());
    }

    private MemberId login(String email, String name) {
        http.devLogin(email, name);
        return new MemberId(
                users.findByGoogleSubject("dev:" + email).orElseThrow().id().value());
    }

    private int rows(MemberId member) {
        return jdbc.queryForObject(
                "select count(*) from loft.studio_regular where studio_id=? and member_id=?::uuid",
                Integer.class,
                studio.value(),
                member.value());
    }

    /** Where the in-flight approval waits while the account is deleted. */
    enum ApprovePause {
        /** After the STU-040 existence check, before anything is saved. */
        AFTER_EXISTS_CHECK,
        /** After the studio and the approved application are saved, before the approval commits. */
        BEFORE_COMMIT
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.EnumSource(ApprovePause.class)
    void accountDeletedWhileItsApprovalIsInFlightLeavesNoStudioOwnedByTheDeletedAccount(ApprovePause pause)
            throws Exception {
        // TD-015 fix round 1: the account is deleted while its approval is in flight. Whichever commits first, no
        // ALLOCATED studio may stay with the deleted id (the approval may succeed and be returned, or be refused).
        var application = applications.submit(victim, "경쟁신청", "");
        var paused = new CountDownLatch(1);
        var resume = new CountDownLatch(1);
        var armed = new AtomicBoolean(true);
        if (pause == ApprovePause.AFTER_EXISTS_CHECK) {
            doAnswer(invocation -> {
                        Object exists = invocation.callRealMethod();
                        if (victim.equals(invocation.getArgument(0)) && armed.compareAndSet(true, false)) {
                            paused.countDown();
                            await(resume);
                        }
                        return exists;
                    })
                    .when(members)
                    .exists(any());
        }
        var transaction = new org.springframework.transaction.support.TransactionTemplate(transactionManager);
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var approve = executor.submit(() -> transaction.executeWithoutResult(status -> {
                allocation.approve(application, other);
                if (pause == ApprovePause.BEFORE_COMMIT) {
                    paused.countDown();
                    try {
                        await(resume);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        throw new IllegalStateException(e);
                    }
                }
            }));
            java.util.concurrent.Future<?> delete;
            try {
                await(paused);
                delete = executor.submit(() -> accounts.delete(new UserId(victim.value())));
                // The delete either finishes without the approval or waits on a lock it holds; both are observable.
                org.awaitility.Awaitility.await()
                        .atMost(10, TimeUnit.SECONDS)
                        .until(() -> delete.isDone() || lockWaiters() > 0);
            } finally {
                resume.countDown();
            }
            try {
                approve.get(10, TimeUnit.SECONDS);
            } catch (java.util.concurrent.ExecutionException refused) {
                assertThat(refused.getCause())
                        .as("an approval that loses the race is refused, not broken")
                        .isInstanceOf(com.jeeklee.loft.shared.exception.AbstractException.class);
            }
            delete.get(10, TimeUnit.SECONDS);
        }
        assertThat(users.findById(new UserId(victim.value()))).isEmpty();
        assertThat(jdbc.queryForObject(
                        "select count(*) from loft.studio where owner_id=? and status='ALLOCATED'",
                        Integer.class,
                        victim.value()))
                .as("ALLOCATED studios owned by the deleted account")
                .isZero();
    }

    @Test
    void ownerAccountDeletionDeletesTheReturnedStudiosRegularsAndBans() {
        // Final review candidate 3: StudioReturned is published from the owner cleanup, itself a BEFORE_COMMIT
        // listener of the deletion. The studio's regulars and bans must still go with it.
        regulars.add(owner, null, victim.value());
        bans.ban(studio, other, 10);

        accounts.delete(new UserId(owner.value()));

        assertThat(studioStatus()).isEqualTo("RETURNED");
        assertThat(rows(victim)).as("regulars of the returned studio").isZero();
        assertThat(banRows()).as("bans of the returned studio").isZero();
    }

    @Test
    void ownerDeletionThatWaitsOnAConcurrentRevokeOfTheStudioStillDeletesTheAccount() throws Exception {
        // Final review F4: the deletion finds the studio active, then waits on the row lock of an admin revoke of it.
        // Once the revoke commits the studio is ended: there is nothing left to return, and the deletion succeeds.
        var revoked = new CountDownLatch(1);
        var resume = new CountDownLatch(1);
        var transaction = new org.springframework.transaction.support.TransactionTemplate(transactionManager);
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var revoke = executor.submit(() -> transaction.executeWithoutResult(status -> {
                allocation.revoke(studio, other, "회수");
                revoked.countDown();
                try {
                    await(resume);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException(e);
                }
            }));
            java.util.concurrent.Future<?> delete;
            try {
                await(revoked);
                delete = executor.submit(() -> accounts.delete(new UserId(owner.value())));
                org.awaitility.Awaitility.await()
                        .atMost(10, TimeUnit.SECONDS)
                        .until(() -> delete.isDone() || lockWaiters() > 0);
                assertThat(delete.isDone())
                        .as("the deletion waits on the revoke's studio row lock")
                        .isFalse();
            } finally {
                resume.countDown();
            }
            revoke.get(10, TimeUnit.SECONDS);
            delete.get(10, TimeUnit.SECONDS);
        }
        assertThat(users.findById(new UserId(owner.value()))).isEmpty();
        assertThat(studioStatus()).isEqualTo("REVOKED");
    }

    private String studioStatus() {
        return jdbc.queryForObject("select status from loft.studio where id=?", String.class, studio.value());
    }

    private int lockWaiters() {
        Integer n = jdbc.queryForObject(
                "select count(*) from pg_stat_activity where wait_event_type = 'Lock' and datname = current_database()",
                Integer.class);
        return n == null ? 0 : n;
    }

    private static void await(CountDownLatch barrier) throws InterruptedException {
        assertThat(barrier.await(10, TimeUnit.SECONDS))
                .as("race barrier reached")
                .isTrue();
    }
}
