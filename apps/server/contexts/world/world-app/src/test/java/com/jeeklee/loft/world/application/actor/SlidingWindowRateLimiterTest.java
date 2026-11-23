package com.jeeklee.loft.world.application.actor;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class SlidingWindowRateLimiterTest {

    private static final Instant T0 = Instant.parse("2026-11-04T12:00:00Z");

    @Test
    void allowsUpToTheLimitInAnyWindow() {
        SlidingWindowRateLimiter limiter = new SlidingWindowRateLimiter(2, Duration.ofSeconds(1));

        assertThat(limiter.tryAcquire(T0)).isTrue();
        assertThat(limiter.tryAcquire(T0.plusMillis(500))).isTrue();
        assertThat(limiter.tryAcquire(T0.plusMillis(999))).isFalse();
        assertThat(limiter.tryAcquire(T0.plusMillis(1000))).isTrue(); // T0 left the window
        assertThat(limiter.tryAcquire(T0.plusMillis(1400))).isFalse();
        assertThat(limiter.tryAcquire(T0.plusMillis(1500))).isTrue();
    }

    @Test
    void rejectedAttemptsDoNotCount() {
        SlidingWindowRateLimiter limiter = new SlidingWindowRateLimiter(1, Duration.ofSeconds(1));

        assertThat(limiter.tryAcquire(T0)).isTrue();
        for (int i = 1; i < 10; i++) {
            assertThat(limiter.tryAcquire(T0.plusMillis(i * 100L))).isFalse();
        }
        assertThat(limiter.tryAcquire(T0.plusMillis(1000))).isTrue();
    }
}
