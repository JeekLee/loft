package com.jeeklee.loft.shared.support.realtime;

import static org.assertj.core.api.Assertions.*;

import java.time.*;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class AuthSocketHelpersTest {
    static final class FakeClock extends Clock {
        Instant now = Instant.parse("2026-11-30T00:00:00Z");

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    @Test
    void frameGuardExpiresAtExactDeadlineAndTimerClosesOnlyOnce() {
        FakeClock clock = new FakeClock();
        AtomicInteger closes = new AtomicInteger();
        List<Runnable> tasks = new ArrayList<>();
        List<Duration> delays = new ArrayList<>();
        AuthSocketExpiry expiry =
                new AuthSocketExpiry(clock, clock.now.plusSeconds(900), closes::incrementAndGet, (delay, task) -> {
                    delays.add(delay);
                    tasks.add(task);
                    return () -> {};
                });
        expiry.arm();
        assertThat(delays).containsExactly(Duration.ofSeconds(900));
        clock.now = clock.now.plusSeconds(899).plusNanos(999999999);
        assertThat(expiry.beforeFrame()).isTrue();
        clock.now = clock.now.plusNanos(1);
        assertThat(expiry.beforeFrame()).isFalse();
        tasks.getFirst().run();
        assertThat(closes).hasValue(1);
        assertThat(AuthSocketExpiry.AUTH_EXPIRED.getCode()).isEqualTo(4410);
    }

    @Test
    void timerAloneExpiresAndEarlyTimerRearmsWhileCloseCancels() {
        FakeClock clock = new FakeClock();
        AtomicInteger closes = new AtomicInteger();
        AtomicInteger cancels = new AtomicInteger();
        List<Runnable> tasks = new ArrayList<>();
        AuthSocketExpiry expiry =
                new AuthSocketExpiry(clock, clock.now.plusSeconds(10), closes::incrementAndGet, (delay, task) -> {
                    tasks.add(task);
                    return cancels::incrementAndGet;
                });
        expiry.arm();
        tasks.getFirst().run();
        assertThat(tasks).hasSize(2);
        clock.now = clock.now.plusSeconds(10);
        tasks.getLast().run();
        assertThat(closes).hasValue(1);
        expiry.close();
        assertThat(cancels.get()).isGreaterThan(0);
        tasks.getFirst().run();
        assertThat(closes).hasValue(1);
    }

    @Test
    void eventBeforeRegistrationInvalidatesPendingHandshakeButAllowsNewClaimsHandshake() {
        AuthRegistrationFence fence = new AuthRegistrationFence(4);
        var pending = fence.begin();
        fence.closeFamily("family");
        AtomicInteger registrations = new AtomicInteger();
        AtomicInteger closes = new AtomicInteger();
        assertThat(fence.register(pending, "user", "family", registrations::incrementAndGet, closes::incrementAndGet))
                .isFalse();
        assertThat(registrations).hasValue(0);
        assertThat(closes).hasValue(1);
        var later = fence.begin();
        assertThat(fence.register(later, "user", "family", registrations::incrementAndGet, closes::incrementAndGet))
                .isTrue();
        fence.closeUser("user");
        assertThat(closes).hasValue(2);
        fence.release(later);
    }

    @Test
    void familyEventPreservesOtherFamilyAndCapacityIsBounded() {
        AuthRegistrationFence fence = new AuthRegistrationFence(2);
        var first = fence.begin();
        var other = fence.begin();
        AtomicInteger a = new AtomicInteger();
        AtomicInteger b = new AtomicInteger();
        fence.register(first, "user", "a", () -> {}, a::incrementAndGet);
        fence.register(other, "user", "b", () -> {}, b::incrementAndGet);
        assertThatThrownBy(() -> fence.begin()).isInstanceOf(IllegalStateException.class);
        fence.closeFamily("a");
        assertThat(a).hasValue(1);
        assertThat(b).hasValue(0);
        fence.release(first);
        var next = fence.begin();
        fence.release(next);
        fence.release(other);
    }

    @Test
    void registrationAndEventShareOneBoundary() throws Exception {
        AuthRegistrationFence fence = new AuthRegistrationFence(2);
        var ticket = fence.begin();
        var inserted = new java.util.concurrent.CountDownLatch(1);
        var complete = new java.util.concurrent.CountDownLatch(1);
        AtomicInteger closes = new AtomicInteger();
        try (var executor = java.util.concurrent.Executors.newVirtualThreadPerTaskExecutor()) {
            var registration = executor.submit(() -> fence.register(
                    ticket,
                    "user",
                    "family",
                    () -> {
                        inserted.countDown();
                        try {
                            assertThat(complete.await(2, java.util.concurrent.TimeUnit.SECONDS))
                                    .isTrue();
                        } catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                            throw new AssertionError(e);
                        }
                    },
                    closes::incrementAndGet));
            assertThat(inserted.await(2, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
            var event = executor.submit(() -> fence.closeFamily("family"));
            complete.countDown();
            assertThat(registration.get(2, java.util.concurrent.TimeUnit.SECONDS))
                    .isTrue();
            event.get(2, java.util.concurrent.TimeUnit.SECONDS);
            assertThat(closes).hasValue(1);
        }
        fence.release(ticket);
    }

    @Test
    void unrelatedEventsDoNotInvalidateAnotherFamilysPendingHandshake() {
        AuthRegistrationFence fence = new AuthRegistrationFence(2);
        var ticket = fence.begin();
        fence.closeFamily("other-family");
        fence.closeUser("other-user");
        AtomicInteger closes = new AtomicInteger();
        assertThat(fence.register(ticket, "user", "family", () -> {}, closes::incrementAndGet))
                .isTrue();
        assertThat(closes).hasValue(0);
        fence.release(ticket);
    }

    @Test
    void pendingEventMemoryIsBoundedAndFailsClosedWhenSaturated() {
        AuthRegistrationFence fence = new AuthRegistrationFence(2);
        var ticket = fence.begin();
        for (int i = 0; i < 65; i++) fence.closeFamily("family-" + i);
        AtomicInteger closes = new AtomicInteger();
        assertThat(fence.register(ticket, "user", "different-family", () -> {}, closes::incrementAndGet))
                .isFalse();
        assertThat(closes).hasValue(1);
        var later = fence.begin();
        assertThat(fence.register(later, "user", "different-family", () -> {}, closes::incrementAndGet))
                .isTrue();
        fence.release(later);
    }
}
