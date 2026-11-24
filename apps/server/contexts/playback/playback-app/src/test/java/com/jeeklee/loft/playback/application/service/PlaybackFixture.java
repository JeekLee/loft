package com.jeeklee.loft.playback.application.service;

import com.jeeklee.loft.playback.application.dto.Actor;
import com.jeeklee.loft.playback.application.dto.ItemView;
import com.jeeklee.loft.playback.application.dto.NowPlayingView;
import com.jeeklee.loft.playback.application.dto.PlaybackStateView;
import com.jeeklee.loft.playback.application.port.UploadLookup.UploadRef;
import com.jeeklee.loft.playback.application.support.Fakes;
import com.jeeklee.loft.playback.application.support.InMemoryChannels;
import com.jeeklee.loft.playback.application.support.MutableClock;
import com.jeeklee.loft.playback.application.support.VirtualPlaybackScheduler;
import com.jeeklee.loft.playback.domain.model.channel.ChannelId;
import com.jeeklee.loft.playback.domain.model.channel.ItemId;
import com.jeeklee.loft.playback.domain.model.common.MemberId;
import com.jeeklee.loft.playback.domain.model.common.UploadId;
import java.time.Instant;
import java.util.OptionalInt;
import java.util.UUID;

/** The playback app wired on fakes, a virtual clock and a virtual scheduler. */
final class PlaybackFixture {

    static final Instant BOOT = Instant.parse("2026-11-05T10:00:00Z");
    static final ChannelId PUBLIC_1 = ChannelId.studio("public-1");
    static final ChannelId PUBLIC_2 = ChannelId.studio("public-2");
    static final String ALLOCATED_ID = "0190f5c4-0000-7000-8000-0000000000aa";
    static final ChannelId ALLOCATED = ChannelId.studio(ALLOCATED_ID);

    static final Actor ALICE = new Actor(new MemberId("00000000-0000-7000-8000-00000000000a"), "앨리스#0001", false);
    static final Actor BOB = new Actor(new MemberId("00000000-0000-7000-8000-00000000000b"), "밥#0002", false);
    static final Actor OWNER = new Actor(new MemberId("00000000-0000-7000-8000-00000000000c"), "주인#0003", false);
    static final Actor ADMIN = new Actor(new MemberId("00000000-0000-7000-8000-0000000000ad"), "관리자#0000", true);

    final MutableClock clock;
    final VirtualPlaybackScheduler scheduler;
    final InMemoryChannels channels;
    final Fakes.Audience audience = new Fakes.Audience();
    final Fakes.Studios studios = new Fakes.Studios();
    final Fakes.Uploads uploads = new Fakes.Uploads();
    final Fakes.Publisher publisher = new Fakes.Publisher();
    final PlaybackEngine engine;
    final QueueService queue;
    final HallPlaylistService hall;
    final StudioPlaylistService playlist;
    private int videos;

    final java.util.List<String> stages = new java.util.ArrayList<>();
    boolean performEnabled;

    PlaybackFixture() {
        this(new MutableClock(BOOT), new InMemoryChannels());
    }

    /** A second server over the same storage, booted at {@code clock}'s time ("restart"). */
    PlaybackFixture(MutableClock clock, InMemoryChannels channels) {
        this(clock, channels, com.jeeklee.loft.playback.application.port.StudioSignFeed.DISABLED);
    }

    PlaybackFixture(
            MutableClock clock,
            InMemoryChannels channels,
            com.jeeklee.loft.playback.application.port.StudioSignFeed signs) {
        this.clock = clock;
        this.channels = channels;
        this.scheduler = new VirtualPlaybackScheduler(clock);
        studios.allocate(ALLOCATED_ID, OWNER.id());
        engine = com.jeeklee.loft.playback.application.service.TestPlaybackEngines.create(
                channels,
                audience,
                uploads,
                publisher,
                scheduler,
                clock,
                new PlaybackChannelTransactions(channels),
                new com.jeeklee.loft.playback.application.port.PerformStages() {
                    @Override
                    public boolean enabled() {
                        return performEnabled;
                    }

                    @Override
                    public void begin(ChannelId channel, ItemId item, MemberId performer) {
                        stages.add("begin:" + item.value());
                    }

                    @Override
                    public void end(ChannelId channel, ItemId item) {
                        stages.add("end:" + item.value());
                    }
                },
                com.jeeklee.loft.playback.application.port.PlaybackMetrics.NONE,
                signs);
        ItemIdGenerator ids = new ItemIdGenerator(clock, new java.security.SecureRandom());
        queue = new QueueService(
                engine,
                studios,
                audience,
                uploads,
                url -> new com.jeeklee.loft.playback.application.port.SoundCloudMetadata.TrackInfo(
                        "12345", url.value(), "Track", "Artist", "https://i1.sndcdn.com/art.jpg"),
                ids,
                clock);
        playlist = new StudioPlaylistService(
                engine,
                studios,
                audience,
                uploads,
                url -> new com.jeeklee.loft.playback.application.port.SoundCloudMetadata.TrackInfo(
                        "12345", url.value(), "Track", "Artist", null),
                ids,
                clock);
        hall = new HallPlaylistService(
                engine,
                uploads,
                url -> new com.jeeklee.loft.playback.application.port.SoundCloudMetadata.TrackInfo(
                        "12345", url.value(), "Track", "Artist", "https://i1.sndcdn.com/art.jpg"),
                ids,
                clock);
    }

    long now() {
        return clock.millis();
    }

    /** A distinct public track URL for each fixture item. */
    String video(long durationMs) {
        String id = String.format("vid%08d", ++videos);
        return "https://soundcloud.com/artist/" + id;
    }

    /** {@code actor} adds a measured track to {@code channel} (they must be inside). */
    ItemView add(Actor actor, ChannelId channel, long durationMs) {
        return queue.addSoundCloud(actor, channel, video(durationMs), OptionalInt.of((int) durationMs));
    }

    UploadId upload(Actor owner, long durationMs) {
        UploadId id = UploadId.of(UUID.randomUUID());
        uploads.put(id, new UploadRef(owner.id(), "Upload " + id.value().substring(0, 4), durationMs, true));
        return id;
    }

    PlaybackStateView state(ChannelId channel) {
        return engine.stateOf(channel);
    }

    ItemId playing(ChannelId channel) {
        NowPlayingView now = state(channel).nowPlaying();
        if (now == null) {
            throw new AssertionError(channel + " is idle");
        }
        return now.item().id();
    }
}
