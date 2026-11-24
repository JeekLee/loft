package com.jeeklee.loft.playback.application.service;

import com.jeeklee.loft.playback.application.enums.StudioSign;
import com.jeeklee.loft.playback.application.port.PlaybackScheduler;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.function.BiConsumer;

/** Single-executor confined, per-studio two-second trailing debounce. Boot state is OFF. */
public final class StudioSignDebouncer {
    public static final Duration STABILITY = Duration.ofSeconds(2);
    private final Clock clock;
    private final PlaybackScheduler scheduler;
    private final BiConsumer<String, StudioSign> output;
    private final Map<String, State> studios = new HashMap<>();

    public StudioSignDebouncer(Clock clock, PlaybackScheduler scheduler, BiConsumer<String, StudioSign> output) {
        this.clock = clock;
        this.scheduler = scheduler;
        this.output = output;
    }

    public void observe(String studio, StudioSign sign) {
        if (sign == StudioSign.OFF && !studios.containsKey(studio)) return;
        State state = studios.computeIfAbsent(studio, id -> new State());
        if (state.current == sign) return;
        state.current = sign;
        state.generation++;
        long generation = state.generation;
        Instant stableAt = clock.instant().plus(STABILITY);
        scheduler.schedule(stableAt, () -> settle(studio, state, sign, generation, stableAt));
    }

    private void settle(String studio, State state, StudioSign sign, long generation, Instant stableAt) {
        if (studios.get(studio) != state || state.generation != generation) return;
        if (state.published == sign && sign != StudioSign.OFF) return;
        // PlaybackScheduler may fire early after a wall-clock adjustment; stability is measured by the Clock.
        if (clock.instant().isBefore(stableAt)) {
            scheduler.schedule(stableAt, () -> settle(studio, state, sign, generation, stableAt));
            return;
        }
        if (state.published != sign) {
            output.accept(studio, sign);
            state.published = sign;
        }
        if (sign == StudioSign.OFF) {
            state.generation++;
            studios.remove(studio, state);
        }
    }

    private static final class State {
        StudioSign current = StudioSign.OFF;
        StudioSign published = StudioSign.OFF;
        long generation;
    }
}
