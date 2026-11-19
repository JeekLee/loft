package com.jeeklee.loft.playback.application.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.playback.application.support.MutableClock;
import com.jeeklee.loft.playback.application.support.VirtualPlaybackScheduler;
import com.jeeklee.loft.playback.domain.model.*;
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
