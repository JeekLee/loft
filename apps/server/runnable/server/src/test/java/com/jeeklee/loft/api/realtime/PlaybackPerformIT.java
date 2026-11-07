package com.jeeklee.loft.api.realtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.jeeklee.loft.playback.application.service.Actor;
import com.jeeklee.loft.playback.application.service.ItemView;
import com.jeeklee.loft.playback.application.service.PlaybackEngine;
import com.jeeklee.loft.playback.application.service.QueueService;
import com.jeeklee.loft.playback.domain.model.ChannelId;
import com.jeeklee.loft.playback.domain.model.MemberId;
import com.jeeklee.loft.playback.domain.model.UploadId;
import com.jeeklee.loft.protocol.v1.*;
import com.jeeklee.loft.support.IntegrationTest;
import com.jeeklee.loft.support.LoftHttp;
import com.jeeklee.loft.upload.application.service.UploadMeta;
import com.jeeklee.loft.upload.application.service.UploadService;
import com.jeeklee.loft.upload.application.testing.Mp3Fixtures;
import com.jeeklee.loft.world.application.command.WorldCommand;
import com.jeeklee.loft.world.application.port.StudioDirectory;
import com.jeeklee.loft.world.domain.model.ParticipantId;
import java.io.ByteArrayInputStream;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

/** Playback commits drive real world stages; reports travel through the real socket, not the actor. */
@IntegrationTest
@ActiveProfiles("e2e")
// Reuse the realtime IT configuration: grace expiry is exercised without a real ten-minute wait.
@TestPropertySource(properties = {"loft.world.capacity=3", "loft.world.grace=1s"})
class PlaybackPerformIT {
    static final ChannelId CHANNEL = ChannelId.studio("public-1");

    @LocalServerPort
    int port;

    @Autowired
    WorldRuntime world;

    @Autowired
    StudioDirectory directory;

    @Autowired
    QueueService queue;

    @Autowired
    PlaybackEngine engine;

    @Autowired
    UploadService uploads;

    @Autowired
    java.time.Clock clock;

    final List<StudioTestClient> clients = new ArrayList<>();

    @BeforeEach
    void load() {
        var loaded = directory.load();
        world.tell(new WorldCommand.LoadDirectory(loaded.studios(), loaded.floors()));
    }

    @AfterEach
    void cleanup() throws Exception {
        for (var client : clients) {
            client.close();
            world.tell(new WorldCommand.Leave(new ParticipantId(client.selfId)));
        }
        await().atMost(Duration.ofSeconds(10))
                .until(() -> clients.stream()
                        .allMatch(c -> world.audience()
                                .spaceOf(new ParticipantId(c.selfId))
                                .isEmpty()));
        await().atMost(Duration.ofSeconds(10))
                .until(() -> engine.stateOf(CHANNEL).nowPlaying() == null);
    }

    StudioTestClient room(String name) throws Exception {
        String cookie = new LoftHttp(port).devLogin(name + "@example.com", name);
        var c = StudioTestClient.connect(port, cookie);
        c.cookie = cookie;
        clients.add(c);
        c.join();
        Thread.sleep(300);
        c.walkTo(112, 144);
        c.entered("public-1", "");
        c.next(ServerMessage::hasPerformState);
        return c;
    }

    ItemView song(StudioTestClient c, int frames, boolean perform) {
        return song(c, frames, perform, com.jeeklee.loft.upload.domain.model.LyricsKind.LRC);
    }

    ItemView song(
            StudioTestClient c, int frames, boolean perform, com.jeeklee.loft.upload.domain.model.LyricsKind kind) {
        var upload = uploads.upload(
                new com.jeeklee.loft.upload.domain.model.MemberId(c.selfId),
                new ByteArrayInputStream(Mp3Fixtures.cbr(frames)),
                "song.mp3",
                new UploadMeta(
                        "song",
                        kind == com.jeeklee.loft.upload.domain.model.LyricsKind.NONE ? null : "[00:00.00]sing",
                        kind),
                null);
        return queue.addUpload(actor(c), CHANNEL, new UploadId(upload.uploadId().value()), perform);
    }

    static Actor actor(StudioTestClient c) {
        return new Actor(new MemberId(c.selfId), "singer", false);
    }

    void report(StudioTestClient c, ItemView item) throws Exception {
        c.send(ClientMessage.newBuilder()
                .setPerformMarginReport(PerformMarginReport.newBuilder()
                        .setItemId(item.id().value())
                        .setChunks(100)
                        .setLateChunks(1)
                        .setMinMarginMs(-10)
                        .setP01MarginMs(30))
                .build());
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.EnumSource(com.jeeklee.loft.upload.domain.model.LyricsKind.class)
    void beginsBySongZeroThenNaturallyReturnsAndIncreasesNextDelayFromSocketReport(
            com.jeeklee.loft.upload.domain.model.LyricsKind kind) throws Exception {
        var a = room("singer");
        var b = room("listener");
        int savedX = a.x, savedY = a.y;
        var first = song(a, 100, true, kind);
        assertThat(first.perform()).isTrue();
        var second = song(a, 2300, false);
        var stage = b.next(m -> m.hasPerformState()
                && m.getPerformState().getItemId().equals(first.id().value()));
        assertThat(stage.getPerformState().getPerformerUserId()).isEqualTo(a.selfId);
        var playing = engine.stateOf(CHANNEL).nowPlaying();
        assertThat(playing.item().id()).isEqualTo(first.id());
        a.send(ClientMessage.newBuilder()
                .setRequestSnapshot(RequestSnapshot.getDefaultInstance())
                .build());
        var booth = a.next(ServerMessage::hasSnapshot).getSnapshot().getPresencesList().stream()
                .filter(p -> p.getUserId().equals(a.selfId))
                .findFirst()
                .orElseThrow();
        assertThat(booth.getX()).isBetween(224, 287);
        // The stage is established during the lead, before accompaniment starts.
        assertThat(clock.millis()).isLessThan(playing.startedAtServerMs());
        report(b, first);
        var next = b.next(m -> m.hasPlaybackState()
                        && m.getPlaybackState().hasNowPlaying()
                        && m.getPlaybackState()
                                .getNowPlaying()
                                .getItem()
                                .getItemId()
                                .equals(second.id().value()))
                .getPlaybackState();
        assertThat(next.getNowPlaying().getDelayMs()).isEqualTo(600);
        assertThat(next.getListenerDelayMs()).isEqualTo(500);
        a.send(ClientMessage.newBuilder()
                .setRequestSnapshot(RequestSnapshot.getDefaultInstance())
                .build());
        var back = a.next(ServerMessage::hasSnapshot).getSnapshot().getPresencesList().stream()
                .filter(p -> p.getUserId().equals(a.selfId))
                .findFirst()
                .orElseThrow();
        assertThat(back.getX()).isEqualTo(savedX);
        assertThat(back.getY()).isEqualTo(savedY);
    }

    @Test
    void absentAdderStartsAsNormalAndEnteringLaterDoesNotBeginStage() throws Exception {
        var a = room("absent");
        var b = room("remaining");
        var first = song(b, 2300, false);
        var absent = song(a, 2300, true);
        a.send(ClientMessage.newBuilder()
                .setLeaveStudio(LeaveStudio.getDefaultInstance())
                .build());
        a.next(ServerMessage::hasStudioExited);
        queue.skip(actor(b), CHANNEL, first.id());
        assertThat(engine.stateOf(CHANNEL).nowPlaying().item().id()).isEqualTo(absent.id());
        b.send(ClientMessage.newBuilder()
                .setRequestSnapshot(RequestSnapshot.getDefaultInstance())
                .build());
        b.next(ServerMessage::hasSnapshot);
        assertThat(b.next(ServerMessage::hasPerformState).getPerformState().getItemId())
                .isEmpty();
        a.entered("public-1", "");
        assertThat(a.next(ServerMessage::hasPerformState).getPerformState().getItemId())
                .isEmpty();
    }

    @Test
    void disconnectAndGraceExpiryLeavePlaybackTimelineUntouched() throws Exception {
        var a = room("disconnect");
        var b = room("stays");
        var item = song(a, 2300, true);
        b.next(m -> m.hasPerformState()
                && m.getPerformState().getItemId().equals(item.id().value()));
        var before = engine.stateOf(CHANNEL).nowPlaying();
        a.close();
        var disconnected =
                b.next(m -> m.hasPerformState() && !m.getPerformState().getPerformerConnected());
        assertThat(disconnected.getPerformState().getItemId())
                .isEqualTo(item.id().value());
        await().atMost(Duration.ofSeconds(15))
                .until(() ->
                        world.audience().spaceOf(new ParticipantId(a.selfId)).isEmpty());
        assertThat(b.next(m -> m.hasPerformState()
                                && m.getPerformState().getItemId().isEmpty())
                        .getPerformState()
                        .getItemId())
                .isEmpty();
        assertThat(engine.stateOf(CHANNEL).nowPlaying()).isEqualTo(before);
    }
}
