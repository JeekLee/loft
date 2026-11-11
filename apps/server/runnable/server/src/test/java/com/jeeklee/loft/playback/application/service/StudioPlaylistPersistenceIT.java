package com.jeeklee.loft.playback.application.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.playback.application.port.ChannelAudience;
import com.jeeklee.loft.playback.application.port.PlaybackScheduler;
import com.jeeklee.loft.playback.application.port.UploadLookup;
import com.jeeklee.loft.playback.application.repository.PlaybackChannelRepository;
import com.jeeklee.loft.playback.domain.model.*;
import com.jeeklee.loft.support.IntegrationTest;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@IntegrationTest
class StudioPlaylistPersistenceIT {
    @Autowired
    PlaybackChannelRepository repository;

    @Autowired
    PlatformTransactionManager transactions;

    @Autowired
    Clock clock;

    private static final ChannelId CHANNEL = ChannelId.studio("persistence-test");
    private static final MemberId OWNER = MemberId.of(UUID.randomUUID());
    private final UploadId upload = UploadId.of(UUID.randomUUID());
    private boolean occupied = true;

    @Test
    void firstTouchPersistsCursorRestartStartsNextAndUploadDeletionAndCloseCoverBothLanes() {
        var tx = new TransactionTemplate(transactions);
        var a = item(1, Lane.PLAYLIST);
        var b = item(2, Lane.PLAYLIST);
        tx.executeWithoutResult(
                status -> repository.save(repository.lock(CHANNEL).add(a, null).add(b, null)));
        PlaybackEngine first = engine();
        assertThat(first.stateOf(CHANNEL).nowPlaying().item().id()).isEqualTo(a.id());
        assertThat(repository.peek(CHANNEL).playlistCursor().itemId()).isEqualTo(a.id());
        PlaybackEngine restarted = engine();
        assertThat(restarted.stateOf(CHANNEL).nowPlaying().item().id()).isEqualTo(b.id());
        assertThat(repository.peek(CHANNEL).playlistCursor().itemId()).isEqualTo(b.id());
        assertThat(repository.referencedUploads()).contains(upload);
        restarted.removeUpload(new UploadId(b.sourceRef()));
        assertThat(restarted.stateOf(CHANNEL).nowPlaying().item().id()).isEqualTo(a.id());
        restarted.removeUpload(upload);
        assertThat(repository.peek(CHANNEL).items()).isEmpty();
        var queue = item(3, Lane.QUEUE);
        tx.executeWithoutResult(
                status -> repository.save(repository.lock(CHANNEL).add(a, null).add(queue, null)));
        restarted.close(CHANNEL);
        assertThat(repository.peek(CHANNEL).items()).isEmpty();
        assertThat(repository.peek(CHANNEL).playlistCursor()).isNull();
    }

    private QueueItem item(long position, Lane lane) {
        return new QueueItem(
                ItemId.of(UUID.randomUUID()),
                CHANNEL,
                position,
                ItemSource.UPLOAD,
                lane == Lane.PLAYLIST && position == 1
                        ? upload.value()
                        : UUID.randomUUID().toString(),
                "song",
                new SongDuration(60000),
                null,
                OWNER,
                "owner",
                false,
                clock.instant(),
                null,
                lane);
    }

    private PlaybackEngine engine() {
        var engine = new PlaybackEngine(
                repository,
                new ChannelAudience() {
                    public boolean isInside(MemberId member, ChannelId channel) {
                        return occupied;
                    }

                    public boolean isOccupied(ChannelId channel) {
                        return occupied;
                    }
                },
                id -> Optional.of(new UploadLookup.UploadRef(OWNER, "upload", 60000, false)),
                (channel, view) -> {},
                new PlaybackScheduler() {
                    public Scheduled schedule(Instant at, Runnable task) {
                        return () -> {};
                    }

                    public Scheduled every(Duration interval, Runnable task) {
                        return () -> {};
                    }
                },
                clock,
                transactions);
        engine.configureStudioPlaylist(true);
        return engine;
    }
}
