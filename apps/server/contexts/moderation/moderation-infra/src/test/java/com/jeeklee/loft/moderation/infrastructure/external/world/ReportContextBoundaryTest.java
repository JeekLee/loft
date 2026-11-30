package com.jeeklee.loft.moderation.infrastructure.external.world;

import static org.assertj.core.api.Assertions.*;

import com.jeeklee.loft.moderation.application.dto.Member;
import com.jeeklee.loft.moderation.application.dto.MemberNickname;
import com.jeeklee.loft.moderation.application.service.ReportContexts;
import com.jeeklee.loft.moderation.domain.model.common.MemberId;
import com.jeeklee.loft.moderation.domain.model.report.ContextPosition;
import com.jeeklee.loft.moderation.domain.model.report.ReportContext;
import com.jeeklee.loft.world.api.internal.WorldAccess;
import java.lang.reflect.Proxy;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import org.junit.jupiter.api.Test;

class ReportContextBoundaryTest {
    private static final Instant NOW = Instant.parse("2026-11-05T10:00:00Z");
    private final AtomicInteger calls = new AtomicInteger();

    private ReportContexts source(Function<Set<String>, CompletableFuture<Map<String, WorldAccess.Location>>> locate) {
        WorldAccess access = (WorldAccess) Proxy.newProxyInstance(
                WorldAccess.class.getClassLoader(), new Class<?>[] {WorldAccess.class}, (proxy, method, args) -> {
                    assertThat(method.getName()).isEqualTo("locate");
                    calls.incrementAndGet();
                    @SuppressWarnings("unchecked")
                    Set<String> users = (Set<String>) args[0];
                    assertThat(users)
                            .containsExactlyInAnyOrder(
                                    "0190f0f0-0000-7000-8000-000000000001", "0190f0f0-0000-7000-8000-000000000002");
                    return locate.apply(users);
                });
        return new ReportContexts(
                new WorldReportContextSource(access, Duration.ofMillis(500)), Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private ReportContext capture(ReportContexts source) {
        return source.capture(
                new MemberId("0190f0f0-0000-7000-8000-000000000001"),
                new Member(
                        new MemberId("0190f0f0-0000-7000-8000-000000000002"), new MemberNickname("솔라", "0002"), false));
    }

    private static WorldAccess.Location at(String floor, String room, int x, int y) {
        return new WorldAccess.Location(floor, room, x, y, false, true, null);
    }

    @Test
    void atomicBatchPreservesSameRoomCoordinatesDespitePresenceFlags() {
        var context = capture(source(users -> CompletableFuture.completedFuture(Map.of(
                "0190f0f0-0000-7000-8000-000000000001",
                at("2", "room", 10, 20),
                "0190f0f0-0000-7000-8000-000000000002",
                at("2", "room", 30, 40)))));
        assertThat(context)
                .isEqualTo(new ReportContext(
                        "솔라#0002", NOW, "studio:room", new ContextPosition(10, 20), new ContextPosition(30, 40)));
        assertThat(calls).hasValue(1);
    }

    @Test
    void differentFloorOrRoomAndOfflineOmitLocation() {
        for (var found : List.of(
                Map.of(
                        "0190f0f0-0000-7000-8000-000000000001",
                        at("1", "room", 1, 2),
                        "0190f0f0-0000-7000-8000-000000000002",
                        at("2", "room", 3, 4)),
                Map.of(
                        "0190f0f0-0000-7000-8000-000000000001",
                        at("1", "room", 1, 2),
                        "0190f0f0-0000-7000-8000-000000000002",
                        at("1", "other", 3, 4)),
                Map.of("0190f0f0-0000-7000-8000-000000000001", at("1", "room", 1, 2)))) {
            assertThat(capture(source(users -> CompletableFuture.completedFuture(found))))
                    .isEqualTo(ReportContext.snapshot("솔라#0002", NOW));
        }
        assertThat(calls).hasValue(3);
    }

    @Test
    void exact500MillisDeadlineAndExceptionalCompletionCostOnlyLocation() {
        var timedOut = new CompletableFuture<Map<String, WorldAccess.Location>>() {
            @Override
            public Map<String, WorldAccess.Location> get(long timeout, TimeUnit unit) throws TimeoutException {
                assertThat(unit.toNanos(timeout))
                        .isEqualTo(Duration.ofMillis(500).toNanos());
                throw new TimeoutException();
            }
        };
        assertThat(capture(source(users -> timedOut))).isEqualTo(ReportContext.snapshot("솔라#0002", NOW));
        assertThat(timedOut.isCancelled()).isFalse();
        assertThat(capture(source(users -> CompletableFuture.failedFuture(new IllegalStateException("actor")))))
                .isEqualTo(ReportContext.snapshot("솔라#0002", NOW));
        assertThat(calls).hasValue(2);
    }

    @Test
    void interruptionRestoresFlagAndSynchronousFailureStillPropagates() {
        var interrupted = new CompletableFuture<Map<String, WorldAccess.Location>>() {
            @Override
            public Map<String, WorldAccess.Location> get(long timeout, TimeUnit unit) throws InterruptedException {
                throw new InterruptedException();
            }
        };
        try {
            assertThat(capture(source(users -> interrupted))).isEqualTo(ReportContext.snapshot("솔라#0002", NOW));
            assertThat(Thread.currentThread().isInterrupted()).isTrue();
        } finally {
            Thread.interrupted();
        }
        var failure = new IllegalStateException("submission failed");
        assertThatThrownBy(() -> capture(source(users -> {
                    throw failure;
                })))
                .isSameAs(failure);
    }
}
