package com.jeeklee.loft.playback.application.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.playback.application.dto.ItemView;
import com.jeeklee.loft.playback.application.dto.NowPlayingView;
import com.jeeklee.loft.playback.application.dto.PlaybackStateView;
import com.jeeklee.loft.playback.application.enums.StudioSign;
import com.jeeklee.loft.playback.application.port.PlaybackScheduler;
import com.jeeklee.loft.playback.application.support.MutableClock;
import com.jeeklee.loft.playback.application.support.VirtualPlaybackScheduler;
import com.jeeklee.loft.playback.domain.model.channel.ChannelId;
import com.jeeklee.loft.playback.domain.model.channel.ItemId;
import com.jeeklee.loft.playback.domain.model.channel.ItemSource;
import com.jeeklee.loft.playback.domain.model.common.MemberId;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;

class StudioSignTest {
    private PlaybackStateView state(boolean perform, boolean playlist) {
        var item = new ItemView(
                new ItemId("01930000-0000-7000-8000-000000000001"),
                ItemSource.UPLOAD,
                "upload",
                "song",
                10000,
                null,
                new MemberId("01930000-0000-7000-8000-000000000002"),
                "member",
                perform,
                false);
        return new PlaybackStateView(
                ChannelId.studio("public-1"), 1, new NowPlayingView(item, 1000, 500, playlist), List.of(), 500);
    }

    @Test
    void initialOffObservationsDoNotRetainHistoricalStudios() throws Exception {
        var clock = new MutableClock(Instant.EPOCH);
        var scheduler = new RecordingScheduler(clock);
        var debounce = new StudioSignDebouncer(clock, scheduler, (id, sign) -> {});
        for (int i = 0; i < 1000; i++) debounce.observe("studio-" + i, StudioSign.OFF);
        assertThat(retainedStudios(debounce)).isZero();
        assertThat(scheduler.callbacks).isEmpty();
    }

    @Test
    void manyClosuresReleaseStatesAndStaleTimersCannotAffectAReplacement() throws Exception {
        var clock = new MutableClock(Instant.EPOCH);
        var scheduler = new RecordingScheduler(clock);
        List<String> published = new ArrayList<>();
        var debounce = new StudioSignDebouncer(clock, scheduler, (id, sign) -> published.add(id + ":" + sign));
        for (int i = 0; i < 1000; i++) debounce.observe("studio-" + i, StudioSign.LIVE);
        scheduler.virtual.advance(Duration.ofSeconds(2));
        assertThat(published).hasSize(1000);
        for (int i = 0; i < 1000; i++) debounce.observe("studio-" + i, StudioSign.OFF);
        scheduler.virtual.advance(Duration.ofSeconds(2));
        assertThat(published).hasSize(2000);
        assertThat(retainedStudios(debounce)).isZero();
        var stale = List.copyOf(scheduler.callbacks);
        debounce.observe("studio-0", StudioSign.LISTEN);
        stale.forEach(Runnable::run);
        assertThat(retainedStudios(debounce)).isEqualTo(1);
        assertThat(published).hasSize(2000);
        scheduler.virtual.advance(Duration.ofSeconds(2));
        assertThat(published).hasSize(2001).endsWith("studio-0:LISTEN");
        stale.forEach(Runnable::run);
        assertThat(retainedStudios(debounce)).isEqualTo(1);
        assertThat(published).hasSize(2001);
        debounce.observe("studio-0", StudioSign.OFF);
        scheduler.virtual.advance(Duration.ofSeconds(2));
        assertThat(retainedStudios(debounce)).isZero();
        List.copyOf(scheduler.callbacks).forEach(Runnable::run);
        assertThat(retainedStudios(debounce)).isZero();
        assertThat(published).hasSize(2002).endsWith("studio-0:OFF");
    }

    @Test
    void anUnpublishedSignReturningToOffIsEvictedWithoutAnOffBroadcast() throws Exception {
        var clock = new MutableClock(Instant.EPOCH);
        var scheduler = new RecordingScheduler(clock);
        List<StudioSign> published = new ArrayList<>();
        var debounce = new StudioSignDebouncer(clock, scheduler, (id, sign) -> published.add(sign));
        debounce.observe("studio", StudioSign.LIVE);
        scheduler.virtual.advance(Duration.ofMillis(500));
        debounce.observe("studio", StudioSign.OFF);
        scheduler.virtual.advance(Duration.ofSeconds(2));
        assertThat(retainedStudios(debounce)).isZero();
        assertThat(published).isEmpty();
        var stale = List.copyOf(scheduler.callbacks);
        debounce.observe("studio", StudioSign.LIVE);
        stale.forEach(Runnable::run);
        assertThat(retainedStudios(debounce)).isEqualTo(1);
        assertThat(published).isEmpty();
        scheduler.virtual.advance(Duration.ofSeconds(2));
        assertThat(published).containsExactly(StudioSign.LIVE);
    }

    /** Retention itself is the regression under test; keep this inspection out of the production API. */
    private static int retainedStudios(StudioSignDebouncer debounce) throws Exception {
        var field = StudioSignDebouncer.class.getDeclaredField("studios");
        field.setAccessible(true);
        return ((Map<?, ?>) field.get(debounce)).size();
    }

    private static final class RecordingScheduler implements PlaybackScheduler {
        final VirtualPlaybackScheduler virtual;
        final List<Runnable> callbacks = new ArrayList<>();

        RecordingScheduler(MutableClock clock) {
            virtual = new VirtualPlaybackScheduler(clock);
        }

        @Override
        public Scheduled schedule(Instant at, Runnable task) {
            callbacks.add(task);
            return virtual.schedule(at, task);
        }

        @Override
        public Scheduled every(Duration period, Runnable task) {
            return virtual.every(period, task);
        }
    }

    @Test
    void derivesPublishedPlaybackIncludingDefaultPlaylistAndClosedIdle() {
        assertThat(StudioSign.from(state(true, false))).isEqualTo(StudioSign.LIVE);
        assertThat(StudioSign.from(state(false, false))).isEqualTo(StudioSign.LISTEN);
        assertThat(StudioSign.from(state(false, true))).isEqualTo(StudioSign.LISTEN);
        var idle = new PlaybackStateView(ChannelId.studio("public-1"), 2, null, List.of(), 500);
        assertThat(StudioSign.from(idle)).isEqualTo(StudioSign.OFF);
    }

    @Test
    void anEarlySchedulerCannotPublishBeforeTwoSecondsOfStability() {
        var clock = new MutableClock(Instant.EPOCH);
        var scheduler = new VirtualPlaybackScheduler(clock);
        List<StudioSign> published = new ArrayList<>();
        var debounce = new StudioSignDebouncer(clock, scheduler, (id, sign) -> published.add(sign));
        scheduler.fireEarlyBy(1000);
        debounce.observe("a", StudioSign.LIVE);
        scheduler.fireEarlyBy(0);
        scheduler.advance(Duration.ofSeconds(1));
        assertThat(published).isEmpty();
        scheduler.advance(Duration.ofSeconds(1));
        assertThat(published).containsExactly(StudioSign.LIVE);
    }

    @Test
    void trailingDebounceIgnoresThrashAndPreservesStableOrderPerStudio() {
        var clock = new MutableClock(Instant.EPOCH);
        var scheduler = new VirtualPlaybackScheduler(clock);
        List<String> published = new ArrayList<>();
        var debounce = new StudioSignDebouncer(clock, scheduler, (id, sign) -> published.add(id + ":" + sign));
        debounce.observe("a", StudioSign.LIVE);
        scheduler.advance(Duration.ofSeconds(2));
        assertThat(published).containsExactly("a:LIVE");
        debounce.observe("a", StudioSign.LISTEN);
        scheduler.advance(Duration.ofMillis(500));
        debounce.observe("a", StudioSign.LIVE);
        scheduler.advance(Duration.ofSeconds(2));
        assertThat(published).containsExactly("a:LIVE");
        debounce.observe("a", StudioSign.LISTEN);
        scheduler.advance(Duration.ofSeconds(1));
        debounce.observe("a", StudioSign.LISTEN); // same state cannot restart stability
        debounce.observe("b", StudioSign.LIVE);
        scheduler.advance(Duration.ofSeconds(1));
        assertThat(published).containsExactly("a:LIVE", "a:LISTEN");
        scheduler.advance(Duration.ofSeconds(1));
        debounce.observe("a", StudioSign.OFF);
        scheduler.advance(Duration.ofSeconds(2));
        assertThat(published).containsExactly("a:LIVE", "a:LISTEN", "b:LIVE", "a:OFF");
    }
}
