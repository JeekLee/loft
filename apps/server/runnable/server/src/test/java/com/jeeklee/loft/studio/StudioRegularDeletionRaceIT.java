package com.jeeklee.loft.studio;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;

import com.jeeklee.loft.identity.application.repository.UserRepository;
import com.jeeklee.loft.identity.application.service.AccountService;
import com.jeeklee.loft.identity.domain.model.UserId;
import com.jeeklee.loft.studio.application.port.StudioMembers;
import com.jeeklee.loft.studio.application.repository.StudioRegularsRepository;
import com.jeeklee.loft.studio.application.service.StudioAllocationService;
import com.jeeklee.loft.studio.application.service.StudioApplicationService;
import com.jeeklee.loft.studio.application.service.StudioRegularsService;
import com.jeeklee.loft.studio.domain.model.MemberId;
import com.jeeklee.loft.studio.domain.model.StudioId;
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
                                new com.jeeklee.loft.world.domain.model.ParticipantId(victim.value()),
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

    private static void await(CountDownLatch barrier) throws InterruptedException {
        assertThat(barrier.await(10, TimeUnit.SECONDS))
                .as("race barrier reached")
                .isTrue();
    }
}
