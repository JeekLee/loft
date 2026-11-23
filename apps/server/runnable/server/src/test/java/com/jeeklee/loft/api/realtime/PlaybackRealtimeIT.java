package com.jeeklee.loft.api.realtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.jeeklee.loft.playback.application.service.Actor;
import com.jeeklee.loft.playback.application.service.HallPlaylistService;
import com.jeeklee.loft.playback.application.service.ItemView;
import com.jeeklee.loft.playback.application.service.PlaybackEngine;
import com.jeeklee.loft.playback.application.service.QueueService;
import com.jeeklee.loft.playback.domain.model.channel.ChannelId;
import com.jeeklee.loft.protocol.v1.PlaybackState;
import com.jeeklee.loft.protocol.v1.ServerMessage;
import com.jeeklee.loft.studio.application.service.AllocatedStudio;
import com.jeeklee.loft.studio.application.service.StudioAllocationService;
import com.jeeklee.loft.studio.application.service.StudioApplicationService;
import com.jeeklee.loft.support.IntegrationTest;
import com.jeeklee.loft.support.LoftHttp;
import com.jeeklee.loft.upload.application.service.UploadMeta;
import com.jeeklee.loft.upload.application.service.UploadService;
import com.jeeklee.loft.upload.application.service.UploadView;
import com.jeeklee.loft.upload.application.testing.Mp3Fixtures;
import com.jeeklee.loft.world.application.command.WorldCommand;
import com.jeeklee.loft.world.application.port.StudioDirectory;
import com.jeeklee.loft.world.domain.model.common.ParticipantId;
import java.io.ByteArrayInputStream;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

/**
 * M5 P6 end to end over real sockets: the playback engine, the world actor's audience copy and occupancy feed, the
 * realtime pushes and RequestPlayback, the upload and studio events. Items are added through playback's use cases
 * (the HTTP layer has its own ITs) with uploads made from generated mp3s; the media endpoint is called over HTTP.
 * Same context configuration as {@link StudioRealtimeIT} (KI-008).
 *
 * <p>Hall (floor 1): public studio door {@code n} is reachable from (112 + 32(n-1), 144).
 */
@IntegrationTest
@ActiveProfiles("e2e")
@TestPropertySource(properties = "loft.identity.admin-bootstrap.email=owner@example.com")
class PlaybackRealtimeIT {

    private static final ChannelId PUBLIC_1 = ChannelId.studio("public-1");
    /** One minute of mp3: nothing ends by itself while a test runs. */
    private static final int MINUTE_FRAMES = 2_300;

    @LocalServerPort
    int port;

    @Autowired
    WorldRuntime world;

    @Autowired
    StudioDirectory directory;

    @Autowired
    QueueService queue;

    @Autowired
    HallPlaylistService hall;

    @Autowired
    PlaybackEngine engine;

    @Autowired
    com.jeeklee.loft.playback.application.service.StudioPlaylistService playlists;

    @Autowired
    UploadService uploads;

    @Autowired
    StudioApplicationService applications;

    @Autowired
    StudioAllocationService allocation;

    @Autowired
    com.jeeklee.loft.studio.application.service.StudioRegularsService regulars;

    @Autowired
    JdbcTemplate jdbc;

    private final List<StudioTestClient> clients = new ArrayList<>();

    @BeforeEach
    void worldFollowsTheCleanDirectory() {
        StudioDirectory.Loaded loaded = directory.load();
        world.tell(new WorldCommand.LoadDirectory(loaded.studios(), loaded.floors()));
    }

    /** Everyone leaves: the channels empty, so no timeline outlives the test's (cleaned) rows. */
    @AfterEach
    void leave() throws Exception {
        for (StudioTestClient client : clients) {
            client.close();
            if (client.selfId != null) {
                world.tell(new WorldCommand.Leave(new ParticipantId(client.selfId)));
            }
        }
        for (StudioTestClient client : clients) {
            if (client.selfId != null) {
                ParticipantId id = new ParticipantId(client.selfId);
                await().atMost(Duration.ofSeconds(10))
                        .until(() -> world.audience().spaceOf(id).isEmpty());
            }
        }
        await().atMost(Duration.ofSeconds(10))
                .until(() -> engine.stateOf(PUBLIC_1).nowPlaying() == null
                        && engine.stateOf(ChannelId.HALL).nowPlaying() == null);
    }

    @Test
    void playbackNeonReachesCorridorAsListenThenLiveThenOffWhenStudioEmpties() throws Exception {
        StudioTestClient corridor = inHall("neon-corridor@example.com", "복도");
        // The shared real context outlives tests: observe the previous test's empty-room OFF before starting.
        corridor.send(com.jeeklee.loft.protocol.v1.ClientMessage.newBuilder()
                .setRequestSnapshot(com.jeeklee.loft.protocol.v1.RequestSnapshot.getDefaultInstance())
                .build());
        var initial = corridor.next(ServerMessage::hasSnapshot).getSnapshot();
        if (initial.getNeonsList().stream().anyMatch(n -> n.getStudioId().equals("public-1"))) {
            corridor.next(m -> m.hasStudioNeonChanged()
                    && m.getStudioNeonChanged().getNeon().getStudioId().equals("public-1")
                    && m.getStudioNeonChanged().getNeon().getSign()
                            == com.jeeklee.loft.protocol.v1.NeonSign.NEON_SIGN_OFF);
        }
        StudioTestClient performer = inHall("neon-performer@example.com", "연주자");
        enterPublic(performer, 1);
        ItemView song = add(performer, PUBLIC_1, "음악");
        var listen = corridor.next(m -> m.hasStudioNeonChanged()
                && m.getStudioNeonChanged().getNeon().getSign()
                        == com.jeeklee.loft.protocol.v1.NeonSign.NEON_SIGN_LISTEN);
        assertThat(listen.getScope().getFloorId()).isEqualTo("1");
        assertThat(listen.getScope().getStudioId()).isEmpty();
        assertThat(listen.getSeq()).isPositive();
        assertThat(listen.getStudioNeonChanged().getNeon().getStudioId()).isEqualTo("public-1");
        queue.addUpload(actor(performer, "연주자"), PUBLIC_1, uploadId(upload(performer, "공연")), true);
        queue.skip(actor(performer, "연주자"), PUBLIC_1, song.id());
        corridor.next(m -> m.hasStudioNeonChanged()
                && m.getStudioNeonChanged().getNeon().getSign()
                        == com.jeeklee.loft.protocol.v1.NeonSign.NEON_SIGN_LIVE);
        // A perform moves its owner to the booth, away from the exit door. Leave the world (as logout does),
        // rather than issuing a LeaveStudio command that must be refused at that position.
        world.tell(new WorldCommand.Leave(new ParticipantId(performer.selfId)));
        corridor.next(m -> m.hasStudioNeonChanged()
                && m.getStudioNeonChanged().getNeon().getSign() == com.jeeklee.loft.protocol.v1.NeonSign.NEON_SIGN_OFF);
    }

    @Test
    void defaultPlaylistStateAndUploadDeletionReachTheRealSocket() throws Exception {
        StudioTestClient admin = inHall("owner@example.com", "사장님");
        Actor manager = new Actor(member(admin), "사장님", true);
        UploadView firstUpload = upload(admin, "기본 첫 곡");
        ItemView first = playlists.addUpload(manager, PUBLIC_1, uploadId(firstUpload), false);
        ItemView second = playlists.addUpload(manager, PUBLIC_1, uploadId(upload(admin, "기본 둘째 곡")), false);
        enterPublic(admin, 1);
        PlaybackState state = latestUntil(admin, value -> value.getPlaylistSize() == 2 && value.hasNowPlaying());
        assertThat(state.getNowPlaying().getFromPlaylist()).isTrue();
        assertThat(state.getNowPlaying().getItem().getItemId())
                .isEqualTo(first.id().value());
        assertThat(state.getPlaylistIndex()).isEqualTo(1);
        assertThat(state.getUpcomingList()).isEmpty();
        assertThat(state.getPlaylistNextList())
                .extracting(value -> value.getItemId())
                .containsExactly(second.id().value());
        uploads.delete(new com.jeeklee.loft.upload.domain.model.common.MemberId(admin.selfId), firstUpload.uploadId());
        PlaybackState advanced = latestUntil(admin, value -> value.getPlaylistSize() == 1 && value.hasNowPlaying());
        assertThat(advanced.getNowPlaying().getItem().getItemId())
                .isEqualTo(second.id().value());
        assertThat(advanced.getNowPlaying().getFromPlaylist()).isTrue();
        assertThat(advanced.getPlaylistIndex()).isEqualTo(1);
        assertThat(advanced.getPlaylistNextList()).isEmpty();
    }

    @Test
    void everyoneInsideHearsTheSameStateAndALateComerGetsItRightAfterEntering() throws Exception {
        StudioTestClient luna = inHall("luna@example.com", "루나");
        StudioTestClient sol = inHall("sol@example.com", "솔라");
        enterPublic(luna, 1);
        enterPublic(sol, 1);

        ItemView first = add(luna, PUBLIC_1, "첫 곡");
        ItemView second = add(luna, PUBLIC_1, "둘째 곡");

        PlaybackState toLuna = latestUntil(luna, s -> s.getUpcomingCount() == 1);
        PlaybackState toSol = latestUntil(sol, s -> s.getUpcomingCount() == 1);
        assertThat(toLuna).isEqualTo(toSol);
        assertThat(toLuna.getChannelId()).isEqualTo("studio:public-1");
        assertThat(toLuna.getNowPlaying().getItem().getItemId())
                .isEqualTo(first.id().value());
        assertThat(toLuna.getUpcoming(0).getItemId()).isEqualTo(second.id().value());

        // Mid-song, a third person comes in: the studio state follows StudioEntered on the same socket.
        StudioTestClient mir = inHall("mir@example.com", "미르");
        // Joining on floor 1 brought the hall's state first (R23).
        assertThat(mir.next(ServerMessage::hasPlaybackState).getPlaybackState().getChannelId())
                .isEqualTo("hall");
        mir.walkTo(112, 144);
        mir.enter("public-1", "");
        List<ServerMessage> seen = mir.until(
                m -> m.hasPlaybackState() && m.getPlaybackState().getChannelId().equals("studio:public-1"));
        assertThat(seen).anyMatch(ServerMessage::hasStudioEntered);
        assertThat(seen.get(seen.size() - 1).getPlaybackState()).isEqualTo(toLuna);
        assertThat(seen.get(seen.size() - 1).getSeq()).isZero();
        assertThat(seen.get(seen.size() - 1).getScope().getStudioId()).isEqualTo("public-1");

        // RequestPlayback answers with the same state.
        mir.requestPlayback();
        assertThat(mir.next(ServerMessage::hasPlaybackState).getPlaybackState()).isEqualTo(toLuna);

        // A skip moves everyone on to the next item, in one state.
        queue.skip(actor(luna, "루나"), PUBLIC_1, first.id());
        for (StudioTestClient client : List.of(luna, sol, mir)) {
            PlaybackState next = latestUntil(
                    client,
                    s -> s.hasNowPlaying()
                            && s.getNowPlaying()
                                    .getItem()
                                    .getItemId()
                                    .equals(second.id().value()));
            assertThat(next.getUpcomingCount()).isZero();
            assertThat(next.getVersion()).isGreaterThan(toLuna.getVersion());
        }
    }

    @Test
    void anAudienceMemberGetsTheMediaAndSomeoneOutsideDoesNot() throws Exception {
        StudioTestClient luna = inHall("luna@example.com", "루나");
        StudioTestClient sol = inHall("sol@example.com", "솔라");
        enterPublic(luna, 1);
        ItemView song = add(luna, PUBLIC_1, "곡");

        HttpResponse<String> inside =
                http().get("/api/playback/items/" + song.id().value() + "/media", luna.cookie);
        HttpResponse<String> outside =
                http().get("/api/playback/items/" + song.id().value() + "/media", sol.cookie);

        assertThat(inside.statusCode()).isEqualTo(200);
        assertThat(inside.body()).contains("\"encoderDelaySamples\":null", "\"encoderPaddingSamples\":null");
        assertThat(inside.body()).contains("\"audioUrl\":\"").contains("/api/storage/local/uploads/");
        assertThat(outside.statusCode()).isEqualTo(403);

        UploadView tagged = uploads.upload(
                new com.jeeklee.loft.upload.domain.model.common.MemberId(luna.selfId),
                new ByteArrayInputStream(Mp3Fixtures.vbr(MINUTE_FRAMES, 576, 1000)),
                "tagged.mp3",
                new UploadMeta("Tagged"),
                null);
        ItemView taggedItem = queue.addUpload(actor(luna, "x"), PUBLIC_1, uploadId(tagged), false);
        HttpResponse<String> taggedMedia =
                http().get("/api/playback/items/" + taggedItem.id().value() + "/media", luna.cookie);
        assertThat(taggedMedia.statusCode()).isEqualTo(200);
        assertThat(taggedMedia.body()).contains("\"encoderDelaySamples\":576", "\"encoderPaddingSamples\":1000");
    }

    @Test
    void whenEveryoneHasLeftTheNextEntryStartsTheNextItemFromTheTop() throws Exception {
        StudioTestClient luna = inHall("luna@example.com", "루나");
        enterPublic(luna, 1);
        ItemView first = add(luna, PUBLIC_1, "첫 곡");
        ItemView second = add(luna, PUBLIC_1, "둘째 곡");
        latestUntil(luna, s -> s.getUpcomingCount() == 1);

        luna.leave();
        luna.next(ServerMessage::hasStudioExited);
        await().atMost(Duration.ofSeconds(5))
                .until(() -> engine.stateOf(PUBLIC_1).nowPlaying() == null);
        assertThat(engine.stateOf(PUBLIC_1).upcoming()).extracting(ItemView::id).containsExactly(second.id());

        long before = System.currentTimeMillis();
        luna.walkTo(112, 144);
        luna.entered("public-1", "");
        PlaybackState again = latestUntil(luna, s -> s.hasNowPlaying());
        assertThat(again.getNowPlaying().getItem().getItemId())
                .isEqualTo(second.id().value());
        assertThat(again.getNowPlaying().getItem().getItemId())
                .isNotEqualTo(first.id().value());
        assertThat(again.getNowPlaying().getStartedAtServerMs()).isGreaterThanOrEqualTo(before + 1_500);
    }

    @Test
    void aChangeInTheSameMomentAsTheEntryStillReachesTheEntrant() throws Exception {
        StudioTestClient luna = inHall("luna@example.com", "루나");
        StudioTestClient sol = inHall("sol@example.com", "솔라");
        enterPublic(luna, 1);
        sol.walkTo(112, 144);
        UploadView upload = upload(luna, "동시");

        // The entry and an add race: whichever the audience copy sees first, Sol ends up with the latest state.
        sol.enter("public-1", "");
        ItemView added = queue.addUpload(actor(luna, "루나"), PUBLIC_1, uploadId(upload), false);
        sol.next(ServerMessage::hasStudioEntered);

        long current = engine.stateOf(PUBLIC_1).version();
        PlaybackState latest = latestUntil(sol, s -> s.getVersion() == current);
        assertThat(latest.getNowPlaying().getItem().getItemId())
                .isEqualTo(added.id().value());
    }

    @Test
    void deletingThePlayingUploadMovesOn() throws Exception {
        StudioTestClient luna = inHall("luna@example.com", "루나");
        enterPublic(luna, 1);
        UploadView doomed = upload(luna, "지울 곡");
        ItemView playing = queue.addUpload(actor(luna, "루나"), PUBLIC_1, uploadId(doomed), false);
        ItemView next = add(luna, PUBLIC_1, "다음 곡");
        latestUntil(luna, s -> s.getUpcomingCount() == 1);

        uploads.delete(new com.jeeklee.loft.upload.domain.model.common.MemberId(luna.selfId), doomed.uploadId());

        PlaybackState after = latestUntil(
                luna,
                s -> s.hasNowPlaying()
                        && !s.getNowPlaying()
                                .getItem()
                                .getItemId()
                                .equals(playing.id().value()));
        assertThat(after.getNowPlaying().getItem().getItemId())
                .isEqualTo(next.id().value());
    }

    @Test
    void queuePolicyPersistsBroadcastsAndUsesRealRegularLookup() throws Exception {
        StudioTestClient ownerClient = inHall("policy-owner@example.com", "주인");
        StudioTestClient guest = inHall("policy-guest@example.com", "손님");
        var owner = new com.jeeklee.loft.studio.domain.model.common.MemberId(ownerClient.selfId);
        var studio = allocation.approve(applications.submit(owner, "권한방", ""), ADMIN);
        var channel = ChannelId.studio(studio.studioId().value());
        ownerClient.rideTo("2");
        guest.rideTo("2");
        ownerClient.walkToDoor(1);
        guest.walkToDoor(1);
        ownerClient.entered(studio.studioId().value(), "");
        guest.entered(studio.studioId().value(), "");
        var actor = new Actor(member(ownerClient), "주인", false);
        var visitor = new Actor(member(guest), "손님", false);
        var playing = add(ownerClient, channel, "첫곡");
        var waiting = add(ownerClient, channel, "둘째곡");
        var policy = com.jeeklee.loft.playback.domain.model.channel.QueuePolicy.OWNER_AND_REGULARS;
        queue.setQueuePolicy(actor, channel, policy);
        var toOwner = latestUntil(ownerClient, state -> state.getQueuePolicy().equals("OWNER_AND_REGULARS"));
        var toGuest = latestUntil(guest, state -> state.getQueuePolicy().equals("OWNER_AND_REGULARS"));
        assertThat(toGuest).isEqualTo(toOwner);
        assertThat(jdbc.queryForObject(
                        "select queue_policy from loft.playback_channel where channel_id=?",
                        String.class,
                        channel.value()))
                .isEqualTo("OWNER_AND_REGULARS");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> queue.remove(visitor, channel, waiting.id()))
                .isInstanceOf(com.jeeklee.loft.shared.exception.ForbiddenException.class);
        regulars.add(owner, null, guest.selfId);
        queue.move(visitor, channel, waiting.id(), 0);
        queue.remove(visitor, channel, waiting.id());
        queue.skip(visitor, channel, playing.id());
        assertThat(latestUntil(guest, state -> !state.hasNowPlaying()).getQueuePolicy())
                .isEqualTo("OWNER_AND_REGULARS");
        regulars.remove(owner, new com.jeeklee.loft.studio.domain.model.common.MemberId(guest.selfId));
        var next = add(ownerClient, channel, "다음곡");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> queue.skip(visitor, channel, next.id()))
                .isInstanceOf(com.jeeklee.loft.shared.exception.ForbiddenException.class);
        queue.setDelay(actor, channel, 800);
        assertThat(engine.stateOf(channel).queuePolicy()).isEqualTo(policy);
    }

    @Test
    void aRevokedStudioLosesItsQueue() throws Exception {
        StudioTestClient luna = inHall("luna@example.com", "루나");
        luna.rideTo("2");
        Thread.sleep(300);
        com.jeeklee.loft.studio.domain.model.common.MemberId owner =
                new com.jeeklee.loft.studio.domain.model.common.MemberId(luna.selfId);
        AllocatedStudio studio = allocation.approve(applications.submit(owner, "루나의 방", ""), ADMIN);
        String studioId = studio.studioId().value();
        ChannelId channel = ChannelId.studio(studioId);
        luna.walkToDoor(1);
        luna.entered(studioId, "");
        add(luna, channel, "곡");
        add(luna, channel, "곡 2");
        latestUntil(luna, s -> s.getUpcomingCount() == 1);

        allocation.revoke(studio.studioId(), ADMIN, "테스트");

        luna.next(ServerMessage::hasStudioExited);
        await().atMost(Duration.ofSeconds(5))
                .until(() -> jdbc.queryForObject(
                                "select count(*) from loft.playback_item where channel_id = ?",
                                Integer.class,
                                channel.value())
                        == 0);
        // Out on floor 2 there is no channel: nothing plays for her.
        luna.requestPlayback();
        assertThat(luna.next(ServerMessage::hasPlaybackState).getPlaybackState())
                .isEqualTo(PlaybackState.getDefaultInstance());
    }

    @Test
    void theHallIsHeardOnFloorOneOutsideTheStudiosOnly() throws Exception {
        StudioTestClient owner = inHall("owner@example.com", "사장님");
        StudioTestClient guest = inHall("guest@example.com", "손님");
        StudioTestClient inside = inHall("inside@example.com", "안쪽");
        StudioTestClient upstairs = inHall("up@example.com", "위층");
        enterPublic(inside, 1);
        upstairs.rideTo("2");
        Thread.sleep(300);
        guest.drain();
        inside.drain();
        upstairs.drain();

        UploadView track = upload(owner, "홀 음악");
        hall.add(new Actor(member(owner), "사장님", true), uploadId(track));

        PlaybackState toGuest = latestUntil(guest, PlaybackState::hasNowPlaying);
        assertThat(toGuest.getChannelId()).isEqualTo("hall");
        assertThat(latestUntil(owner, PlaybackState::hasNowPlaying)).isEqualTo(toGuest);
        inside.assertNothing(
                m -> m.hasPlaybackState() && m.getPlaybackState().getChannelId().equals("hall"), 500);
        upstairs.assertNothing(ServerMessage::hasPlaybackState, 300);

        // Coming out of the studio onto floor 1 (R23) brings the hall state with it.
        inside.leave();
        List<ServerMessage> out = inside.until(
                m -> m.hasPlaybackState() && m.getPlaybackState().getChannelId().equals("hall"));
        assertThat(out).anyMatch(ServerMessage::hasStudioExited);
        assertThat(out.get(out.size() - 1).getPlaybackState()).isEqualTo(toGuest);
        assertThat(out.get(out.size() - 1).getScope().getFloorId()).isEqualTo("1");
    }

    private static final com.jeeklee.loft.studio.domain.model.common.MemberId ADMIN =
            new com.jeeklee.loft.studio.domain.model.common.MemberId(
                    UUID.randomUUID().toString());

    // --- helpers

    private StudioTestClient inHall(String email, String name) throws Exception {
        String cookie = http().devLogin(email, name);
        StudioTestClient client = StudioTestClient.connect(port, cookie);
        client.cookie = cookie;
        clients.add(client);
        client.join();
        Thread.sleep(300); // a fresh movement budget (R28) before the first step
        return client;
    }

    private static void enterPublic(StudioTestClient client, int n) throws Exception {
        client.walkTo(112 + 32 * (n - 1), 144);
        client.entered("public-" + n, "");
    }

    /** The last PlaybackState received once one matches {@code done} (within 5 s), skipping older ones. */
    private static PlaybackState latestUntil(StudioTestClient client, java.util.function.Predicate<PlaybackState> done)
            throws InterruptedException {
        while (true) {
            PlaybackState state = client.next(ServerMessage::hasPlaybackState).getPlaybackState();
            if (done.test(state)) {
                return state;
            }
        }
    }

    private ItemView add(StudioTestClient client, ChannelId channel, String title) {
        UploadView upload = upload(client, title);
        return queue.addUpload(actor(client, "x"), channel, uploadId(upload), false);
    }

    private UploadView upload(StudioTestClient client, String title) {
        return uploads.upload(
                new com.jeeklee.loft.upload.domain.model.common.MemberId(client.selfId),
                new ByteArrayInputStream(Mp3Fixtures.cbr(MINUTE_FRAMES)),
                title + ".mp3",
                new UploadMeta(title),
                null);
    }

    private static com.jeeklee.loft.playback.domain.model.common.UploadId uploadId(UploadView upload) {
        return new com.jeeklee.loft.playback.domain.model.common.UploadId(
                upload.uploadId().value());
    }

    private static com.jeeklee.loft.playback.domain.model.common.MemberId member(StudioTestClient client) {
        return new com.jeeklee.loft.playback.domain.model.common.MemberId(client.selfId);
    }

    private static Actor actor(StudioTestClient client, String name) {
        return new Actor(member(client), name, false);
    }

    private LoftHttp http() {
        return new LoftHttp(port);
    }
}
