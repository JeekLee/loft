package com.jeeklee.loft.api.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class HttpRateLimiterTest {

    private static final Duration MINUTE = Duration.ofMinutes(1);

    private final MutableClock clock = new MutableClock(Instant.parse("2026-11-05T10:00:00Z"));
    private final HttpRateLimiter limiter = new HttpRateLimiter(clock, 100);

    @Test
    void soundCloudResolveBudgetTripsAndRecoversAcrossTheTwoRoutes() throws Exception {
        var studio = com.jeeklee.loft.playback.api.api.PlaybackApi.class
                .getMethod("resolveStudioSoundCloud", String.class, String.class, String.class)
                .getAnnotation(com.jeeklee.loft.shared.ratelimit.RateLimited.class);
        var hall = com.jeeklee.loft.playback.api.api.AdminHallPlaylistApi.class
                .getMethod("resolveHallSoundCloud", String.class, String.class)
                .getAnnotation(com.jeeklee.loft.shared.ratelimit.RateLimited.class);
        assertThat(studio.key()).isEqualTo("playback-soundcloud-resolve");
        assertThat(hall).isEqualTo(studio);
        assertThat(studio.permits()).isEqualTo(20);
        assertThat(studio.windowSeconds()).isEqualTo(60);
        for (int i = 0; i < 20; i++) {
            assertThat(limiter.acquire("alice", i % 2 == 0 ? studio.key() : hall.key(), studio.permits(), MINUTE))
                    .isEmpty();
        }
        assertThat(limiter.acquire("alice", studio.key(), 20, MINUTE)).contains(MINUTE);
        assertThat(limiter.acquire("bob", studio.key(), 20, MINUTE)).isEmpty();
        assertThat(limiter.acquire("alice", "playback-add", 10, MINUTE)).isEmpty();
        clock.advance(MINUTE);
        assertThat(limiter.acquire("alice", hall.key(), 20, MINUTE)).isEmpty();
    }

    @Test
    void allowsPermitsPerWindowThenTellsWhenToRetry() {
        for (int i = 0; i < 5; i++) {
            assertThat(limiter.acquire("alice", "nickname", 5, MINUTE)).isEmpty();
            clock.advance(Duration.ofSeconds(10));
        }
        // 50 s after the first call: the first call leaves the window in 10 s.
        assertThat(limiter.acquire("alice", "nickname", 5, MINUTE)).contains(Duration.ofSeconds(10));
    }

    @Test
    void windowSlidesInsteadOfResetting() {
        for (int i = 0; i < 5; i++) {
            assertThat(limiter.acquire("alice", "nickname", 5, MINUTE)).isEmpty();
            clock.advance(Duration.ofSeconds(10));
        }
        clock.advance(Duration.ofSeconds(10)); // t = 60 s: the first call (t = 0) has left the window
        assertThat(limiter.acquire("alice", "nickname", 5, MINUTE)).isEmpty();
        // Only one slot freed: the next call waits for the t = 10 s call to leave.
        assertThat(limiter.acquire("alice", "nickname", 5, MINUTE)).contains(Duration.ofSeconds(10));
    }

    @Test
    void refusedCallsDoNotCount() {
        assertThat(limiter.acquire("alice", "report", 1, MINUTE)).isEmpty();
        clock.advance(Duration.ofSeconds(30));
        assertThat(limiter.acquire("alice", "report", 1, MINUTE)).isPresent();
        clock.advance(Duration.ofSeconds(30));
        assertThat(limiter.acquire("alice", "report", 1, MINUTE)).isEmpty();
    }

    @Test
    void budgetsArePerUserAndKey() {
        assertThat(limiter.acquire("alice", "avatar", 1, MINUTE)).isEmpty();
        assertThat(limiter.acquire("alice", "avatar", 1, MINUTE)).isPresent();
        assertThat(limiter.acquire("bob", "avatar", 1, MINUTE)).isEmpty();
        assertThat(limiter.acquire("alice", "nickname", 1, MINUTE)).isEmpty();
    }

    @Test
    void retryAfterIsNeverBelowAMillisecondOfTheWindow() {
        assertThat(limiter.acquire("alice", "x", 1, MINUTE)).isEmpty();
        clock.advance(MINUTE.minusMillis(1));
        assertThat(limiter.acquire("alice", "x", 1, MINUTE)).contains(Duration.ofMillis(1));
    }

    @Test
    void clearStartsEveryBudgetAfresh() {
        assertThat(limiter.acquire("alice", "x", 1, MINUTE)).isEmpty();
        assertThat(limiter.acquire("alice", "x", 1, MINUTE)).isPresent();

        limiter.clear();

        assertThat(limiter.trackedKeys()).isZero();
        assertThat(limiter.acquire("alice", "x", 1, MINUTE)).isEmpty();
    }

    @Test
    void forgetsIdleUsersSoMemoryStaysBounded() {
        HttpRateLimiter small = new HttpRateLimiter(clock, 3);
        for (int i = 0; i < 3; i++) {
            assertThat(small.acquire("user-" + i, "x", 1, MINUTE)).isEmpty();
        }
        assertThat(small.trackedKeys()).isEqualTo(3);
        clock.advance(MINUTE);
        // Full: the next new key sweeps the idle windows first.
        assertThat(small.acquire("user-new", "x", 1, MINUTE)).isEmpty();
        assertThat(small.trackedKeys()).isEqualTo(1);
    }

    @Test
    void neverTracksMoreKeysThanItsBound() {
        HttpRateLimiter small = new HttpRateLimiter(clock, 2);
        assertThat(small.acquire("a", "x", 1, MINUTE)).isEmpty();
        assertThat(small.acquire("b", "x", 1, MINUTE)).isEmpty();
        // Nobody is idle yet: a third user is let through untracked (fail open) rather than growing the map.
        assertThat(small.acquire("c", "x", 1, MINUTE)).isEmpty();
        assertThat(small.acquire("c", "x", 1, MINUTE)).isEmpty();
        assertThat(small.trackedKeys()).isEqualTo(2);
        // Known users stay limited.
        assertThat(small.acquire("a", "x", 1, MINUTE)).isPresent();
    }
}
