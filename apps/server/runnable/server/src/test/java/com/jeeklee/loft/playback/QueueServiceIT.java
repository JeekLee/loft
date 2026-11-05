package com.jeeklee.loft.playback;

import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.playback.application.port.ChannelAudience;
import com.jeeklee.loft.playback.application.port.PlaybackScheduler;
import com.jeeklee.loft.playback.application.port.StudioDirectoryView;
import com.jeeklee.loft.playback.application.port.UploadLookup;
import com.jeeklee.loft.playback.application.port.YouTubeMetadata;
import com.jeeklee.loft.playback.application.port.YouTubeMetadata.VideoInfo;
import com.jeeklee.loft.playback.application.repository.PlaybackChannelRepository;
import com.jeeklee.loft.playback.application.service.Actor;
import com.jeeklee.loft.playback.application.service.HallPlaylistService;
import com.jeeklee.loft.playback.application.service.ItemIdGenerator;
import com.jeeklee.loft.playback.application.service.ItemView;
import com.jeeklee.loft.playback.application.service.PlaybackEngine;
import com.jeeklee.loft.playback.application.service.PlaybackStateView;
import com.jeeklee.loft.playback.application.service.QueueService;
import com.jeeklee.loft.playback.domain.model.ChannelId;
import com.jeeklee.loft.playback.domain.model.MemberId;
import com.jeeklee.loft.playback.domain.model.QueueItem;
import com.jeeklee.loft.studio.application.event.StudioRevoked;
import com.jeeklee.loft.studio.domain.model.FloorSlot;
import com.jeeklee.loft.studio.domain.model.NoticeId;
import com.jeeklee.loft.studio.domain.model.Reason;
import com.jeeklee.loft.studio.domain.model.StudioId;
import com.jeeklee.loft.studio.domain.model.StudioName;
import com.jeeklee.loft.support.IntegrationTest;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.OptionalLong;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The playback BC on the real schema (Flyway V8, renumbered at merge): queues survive a restart, reorders stay
 * consistent, concurrent adds never share a position, and a revoked studio loses its queue. Engines are built by
 * hand on the context's repository and transactions (everyone inside, a fake YouTube): no new Spring context
 * (KI-008).
 */
@IntegrationTest
class QueueServiceIT {

    private static final ChannelId PUBLIC_1 = ChannelId.studio("public-1");

    @Autowired
    PlaybackChannelRepository repository;

    @Autowired
    PlatformTransactionManager transactionManager;

    @Autowired
    StudioDirectoryView studios;

    @Autowired
    Clock clock;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    ApplicationEventPublisher events;

    @Autowired
    QueueService contextQueue;

    @Autowired
    HallPlaylistService contextHall;

    @Test
    void soundCloudPersistsAcrossReloadAndReorder() {
        Server server = new Server();
        ItemView item = server.queue.addSoundCloud(
                actor(901), PUBLIC_1, "https://m.soundcloud.com/artist/track?si=1", OptionalInt.of(120000));
        assertThat(item.sourceRef()).isEqualTo("12345");
        assertThat(item.title()).isEqualTo("Artist - Track");
        assertThat(item.sourceUrl()).isEqualTo("https://soundcloud.com/artist/track");
        QueueItem stored = repository.findItem(item.id()).orElseThrow();
        assertThat(stored.sourceUrl()).isEqualTo(item.sourceUrl());
        assertThat(stored.withPosition(10).sourceUrl()).isEqualTo(item.sourceUrl());
        assertThat(new Server(false).engine.stateOf(PUBLIC_1).upcoming()).anySatisfy(reloaded -> {
            assertThat(reloaded.id()).isEqualTo(item.id());
            assertThat(reloaded.sourceUrl()).isEqualTo(item.sourceUrl());
        });
    }

    @Test
    void theStudioAdapterKnowsThePublicStudiosAndNothingElse() {
        assertThat(studios.studio("public-1")).isPresent();
        assertThat(studios.studio("public-2")).isPresent();
        assertThat(studios.studio(UUID.randomUUID().toString())).isEmpty();
        assertThat(studios.studio("not a studio id at all, far too long to be one"))
                .isEmpty();
    }

    @Test
    void aStoredQueueIsWhatARestartedServerSees() {
        Server first = new Server();
        ItemView a = first.add(actor(1), 60_000);
        ItemView b = first.add(actor(2), 90_000);
        ItemView c = first.add(actor(1), 30_000);
        first.queue.setDelay(admin(), PUBLIC_1, 750);

        Server restarted = new Server(false);
        PlaybackStateView state = restarted.engine.stateOf(PUBLIC_1);

        assertThat(state.nowPlaying()).isNull();
        assertThat(state.listenerDelayMs()).isEqualTo(750);
        assertThat(state.upcoming()).containsExactly(a, b, c);
        assertThat(state.upcoming().get(1).addedByName()).isEqualTo("사람2#0002");
    }

    @Test
    void reordersStayConsistentInTheDatabase() {
        Server server = new Server();
        List<ItemView> added = new ArrayList<>();
        for (int i = 1; i <= 5; i++) {
            added.add(server.add(actor(i), 60_000));
        }
        // added[0] plays; move the last waiting item to the front, then the front one to the end.
        server.queue.move(admin(), PUBLIC_1, added.get(4).id(), 0);
        server.queue.move(admin(), PUBLIC_1, added.get(1).id(), 99);

        List<String> expected = List.of(
                added.get(0).id().value(),
                added.get(4).id().value(),
                added.get(2).id().value(),
                added.get(3).id().value(),
                added.get(1).id().value());
        assertThat(jdbc.queryForList(
                        "select id::text from loft.playback_item where channel_id = ? order by position",
                        String.class,
                        PUBLIC_1.value()))
                .containsExactlyElementsOf(expected);
        assertThat(jdbc.queryForList(
                        "select position from loft.playback_item where channel_id = ? order by position",
                        Long.class,
                        PUBLIC_1.value()))
                .containsExactly(1L, 2L, 3L, 4L, 5L);
        assertThat(new Server(false).engine.stateOf(PUBLIC_1).upcoming())
                .extracting(v -> v.id().value())
                .containsExactlyElementsOf(expected);
    }

    @Test
    void concurrentAddsFromTwoEnginesNeverShareAPosition() throws Exception {
        // Two engines do not share their in-memory locks: only the row lock serializes them.
        Server one = new Server();
        Server two = new Server();
        int perEngine = 10;
        ExecutorService pool = Executors.newFixedThreadPool(4);
        CountDownLatch go = new CountDownLatch(1);
        List<Future<ItemView>> results = new ArrayList<>();
        for (int i = 0; i < perEngine * 2; i++) {
            Server server = i % 2 == 0 ? one : two;
            Actor actor = actor(100 + i);
            results.add(pool.submit((Callable<ItemView>) () -> {
                go.await();
                return server.add(actor, 60_000);
            }));
        }
        go.countDown();
        for (Future<ItemView> result : results) {
            result.get();
        }
        pool.shutdown();

        List<Long> positions = jdbc.queryForList(
                "select position from loft.playback_item where channel_id = ? order by position",
                Long.class,
                PUBLIC_1.value());
        assertThat(positions).hasSize(perEngine * 2).doesNotHaveDuplicates();
    }

    @Test
    void aFinishedItemIsDeletedAndAClearedChannelIsGone() {
        Server server = new Server();
        ItemView a = server.add(actor(1), 60_000);
        ItemView b = server.add(actor(1), 60_000);

        server.queue.skip(actor(1), PUBLIC_1, a.id());

        assertThat(count(PUBLIC_1)).isEqualTo(1);
        assertThat(server.engine.stateOf(PUBLIC_1).nowPlaying().item().id()).isEqualTo(b.id());

        server.queue.clear(PUBLIC_1);

        assertThat(count(PUBLIC_1)).isZero();
        assertThat(jdbc.queryForObject(
                        "select count(*) from loft.playback_channel where channel_id = ?",
                        Integer.class,
                        PUBLIC_1.value()))
                .isZero();
    }

    @Test
    void aRevokedStudioLosesItsQueue() {
        String studioId = UUID.randomUUID().toString();
        ChannelId channel = ChannelId.studio(studioId);
        insertItems(channel, 3);
        assertThat(count(channel)).isEqualTo(3);

        new TransactionTemplate(transactionManager)
                .executeWithoutResult(status -> events.publishEvent(new StudioRevoked(
                        new StudioId(studioId),
                        new com.jeeklee.loft.studio.domain.model.MemberId(
                                UUID.randomUUID().toString()),
                        FloorSlot.of(2, 1),
                        StudioName.of("방"),
                        Reason.of("규칙 위반"),
                        new NoticeId(UUID.randomUUID().toString()))));

        assertThat(count(channel)).isZero();
    }

    @Test
    void aFirstLookAtAnUntouchedChannelWritesNothing() {
        Server server = new Server(false);

        assertThat(server.engine.stateOf(ChannelId.studio("public-2")).upcoming())
                .isEmpty();
        assertThat(server.engine.stateOf(ChannelId.HALL).nowPlaying()).isNull();

        assertThat(jdbc.queryForObject("select count(*) from loft.playback_channel", Integer.class))
                .isZero();
    }

    @Test
    void theContextBootsWithNobodyInAnyChannel() {
        Actor admin = admin();
        // Nobody is in the world, so nobody is in an audience: adding is refused, the admin may look.
        assertThat(contextQueue.state(admin, PUBLIC_1).nowPlaying()).isNull();
        assertThat(contextHall.state(admin).upcoming()).isEmpty();
    }

    /** Puts {@code n} items straight into storage (a channel the studio directory does not need to know). */
    private void insertItems(ChannelId channel, int n) {
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            var stored = repository.lock(channel);
            ItemIdGenerator ids = new ItemIdGenerator(clock);
            for (int i = 0; i < n; i++) {
                stored = stored.add(
                        new QueueItem(
                                ids.next(),
                                channel,
                                0,
                                com.jeeklee.loft.playback.domain.model.ItemSource.YOUTUBE,
                                "dQw4w9WgXcQ",
                                "song " + i,
                                new com.jeeklee.loft.playback.domain.model.SongDuration(60_000),
                                null,
                                actor(i).id(),
                                actor(i).name(),
                                false,
                                clock.instant()),
                        null);
            }
            repository.save(stored);
        });
    }

    private int count(ChannelId channel) {
        Integer count = jdbc.queryForObject(
                "select count(*) from loft.playback_item where channel_id = ?", Integer.class, channel.value());
        return count == null ? 0 : count;
    }

    private static Actor actor(int n) {
        return new Actor(
                new MemberId(String.format("00000000-0000-7000-8000-%012d", n)),
                String.format("사람%d#%04d", n, n),
                false);
    }

    private static Actor admin() {
        return new Actor(new MemberId("00000000-0000-7000-8000-0000000000ad"), "관리자#0000", true);
    }

    /** One "server": its own engine and services over the shared database. */
    private final class Server {
        final PlaybackEngine engine;
        final QueueService queue;

        Server() {
            this(true);
        }

        Server(boolean everyoneInside) {
            ChannelAudience audience = new ChannelAudience() {
                @Override
                public boolean isInside(MemberId member, ChannelId channel) {
                    return everyoneInside;
                }

                @Override
                public boolean isOccupied(ChannelId channel) {
                    return everyoneInside;
                }
            };
            UploadLookup uploads = id -> Optional.empty();
            YouTubeMetadata youtube = video -> new VideoInfo("Video " + video.value(), OptionalLong.empty());
            PlaybackScheduler scheduler = new PlaybackScheduler() {
                @Override
                public Scheduled schedule(java.time.Instant at, Runnable task) {
                    return () -> {};
                }

                @Override
                public Scheduled every(java.time.Duration period, Runnable task) {
                    return () -> {};
                }
            };
            engine = new PlaybackEngine(
                    repository, audience, uploads, (channel, state) -> {}, scheduler, clock, transactionManager);
            queue = new QueueService(
                    engine,
                    studios,
                    audience,
                    uploads,
                    youtube,
                    url -> new com.jeeklee.loft.playback.application.port.SoundCloudMetadata.TrackInfo(
                            "12345", url.value(), "Track", "Artist", "https://i1.sndcdn.com/art.jpg"),
                    new ItemIdGenerator(clock),
                    clock);
        }

        ItemView add(Actor actor, int durationMs) {
            return queue.addYouTube(actor, PUBLIC_1, "https://youtu.be/dQw4w9WgXcQ", OptionalInt.of(durationMs));
        }
    }
}
