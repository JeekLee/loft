package com.jeeklee.loft.api.realtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jeeklee.loft.notification.application.service.FriendPerformAlerts;
import com.jeeklee.loft.playback.application.dto.Actor;
import com.jeeklee.loft.playback.application.dto.ItemView;
import com.jeeklee.loft.playback.application.event.PerformStarted;
import com.jeeklee.loft.playback.application.service.PlaybackEngine;
import com.jeeklee.loft.playback.application.service.QueueService;
import com.jeeklee.loft.playback.domain.model.channel.ChannelId;
import com.jeeklee.loft.playback.domain.model.common.UploadId;
import com.jeeklee.loft.protocol.v1.*;
import com.jeeklee.loft.studio.application.service.StudioAllocationService;
import com.jeeklee.loft.studio.application.service.StudioApplicationService;
import com.jeeklee.loft.studio.domain.model.common.MemberId;
import com.jeeklee.loft.support.IntegrationTest;
import com.jeeklee.loft.support.LoftHttp;
import com.jeeklee.loft.track.application.dto.TrackMeta;
import com.jeeklee.loft.track.application.service.TrackService;
import com.jeeklee.loft.track.application.testing.Mp3Fixtures;
import com.jeeklee.loft.world.application.dto.WorldCommand;
import com.jeeklee.loft.world.application.port.StudioDirectory;
import com.jeeklee.loft.world.domain.model.common.ParticipantId;
import java.io.ByteArrayInputStream;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.ApplicationEvent;
import org.springframework.context.ApplicationListener;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.PayloadApplicationEvent;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

/**
 * M22 P: a real perform (queue → PlaybackEngine → world stage → PerformStageEvents) reaches friends as
 * FRIEND_PERFORM_STARTED items through the perform-stage-events thread, the notification consumer and the
 * after-commit push.
 */
@IntegrationTest
@org.junit.jupiter.api.extension.ExtendWith(com.jeeklee.loft.support.NotificationOutboxTestDelivery.class)
@ActiveProfiles("e2e")
class FriendPerformAlertIT {
    private static final com.jeeklee.loft.studio.domain.model.common.MemberId ADMIN =
            new MemberId(UUID.randomUUID().toString());

    @LocalServerPort
    int port;

    @Autowired
    com.jeeklee.loft.world.application.port.WorldExecution world;

    @Autowired
    StudioDirectory directory;

    @Autowired
    StudioApplicationService applications;

    @Autowired
    StudioAllocationService allocation;

    @Autowired
    QueueService queue;

    @Autowired
    PlaybackEngine engine;

    @Autowired
    TrackService uploads;

    @Autowired
    FriendPerformAlerts alerts;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    ConfigurableApplicationContext context;

    final ObjectMapper json = new ObjectMapper();
    final List<StudioTestClient> clients = new ArrayList<>();
    LoftHttp http;
    StudioTestClient singer;
    String studio;
    ChannelId channel;

    @BeforeEach
    void setup() throws Exception {
        http = new LoftHttp(port);
        singer = user("singer");
        studio = allocation
                .approve(applications.submit(new MemberId(singer.selfId), "새벽 작업실", ""), ADMIN)
                .studioId()
                .value();
        channel = ChannelId.studio(studio);
        var loaded = directory.load();
        world.tell(new WorldCommand.LoadDirectory(loaded.studios(), loaded.floors()));
        singer.send(ClientMessage.newBuilder()
                .setVisitOwnStudio(VisitOwnStudio.getDefaultInstance())
                .build());
        singer.next(ServerMessage::hasStudioEntered);
    }

    @AfterEach
    void cleanup() throws Exception {
        for (var client : clients) {
            client.close();
            if (client.selfId != null) world.tell(new WorldCommand.Leave(new ParticipantId(client.selfId)));
        }
        await().atMost(Duration.ofSeconds(10))
                .until(() -> engine.stateOf(channel).nowPlaying() == null);
    }

    StudioTestClient user(String name) throws Exception {
        String unique = name + UUID.randomUUID().toString().substring(0, 6);
        String cookie = http.devLogin(unique + "@example.com", name);
        var client = StudioTestClient.connect(port, cookie);
        client.cookie = cookie;
        client.join();
        clients.add(client);
        return client;
    }

    void befriend(StudioTestClient a, StudioTestClient b) {
        assertThat(http.send("POST", "/api/friends/requests", a.cookie, "{\"userId\":\"" + b.selfId + "\"}", true)
                        .statusCode())
                .isEqualTo(201);
        assertThat(http.send("POST", "/api/friends/requests/" + a.selfId + "/accept", b.cookie, null, true)
                        .statusCode())
                .isEqualTo(200);
    }

    ItemView perform() throws Exception {
        var upload = uploads.upload(
                new com.jeeklee.loft.track.domain.model.common.MemberId(singer.selfId),
                new ByteArrayInputStream(Mp3Fixtures.cbr(2300)),
                "song.mp3",
                new TrackMeta("song"),
                null);
        var item = queue.addUpload(
                new Actor(new com.jeeklee.loft.playback.domain.model.common.MemberId(singer.selfId), "singer", false),
                channel,
                new UploadId(upload.uploadId().value()),
                true);
        singer.next(m -> m.hasPerformState()
                && m.getPerformState().getItemId().equals(item.id().value()));
        return item;
    }

    void stop(ItemView item) throws Exception {
        queue.skip(
                new Actor(new com.jeeklee.loft.playback.domain.model.common.MemberId(singer.selfId), "singer", false),
                channel,
                item.id());
        singer.next(m -> m.hasPerformState() && m.getPerformState().getItemId().isEmpty());
    }

    static boolean isPerformPush(ServerMessage m) {
        return m.hasNotificationsChanged()
                && m.getNotificationsChanged().getUpsertedList().stream()
                        .anyMatch(i -> i.getKind() == NotificationKind.NOTIFICATION_KIND_FRIEND_PERFORM_STARTED);
    }

    static NotificationPerform performOf(ServerMessage m) {
        return m.getNotificationsChanged().getUpsertedList().stream()
                .filter(i -> i.getKind() == NotificationKind.NOTIFICATION_KIND_FRIEND_PERFORM_STARTED)
                .findFirst()
                .orElseThrow()
                .getPerform();
    }

    static NotificationItem pushedPerform(StudioTestClient c) throws Exception {
        var changed = c.next(FriendPerformAlertIT::isPerformPush).getNotificationsChanged();
        return changed.getUpsertedList().stream()
                .filter(i -> i.getKind() == NotificationKind.NOTIFICATION_KIND_FRIEND_PERFORM_STARTED)
                .findFirst()
                .orElseThrow();
    }

    /** The perform items of the REST inbox (befriending also leaves friend-request items). */
    List<JsonNode> inbox(StudioTestClient c) throws Exception {
        var response = http.get("/api/me/notifications", c.cookie);
        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        List<JsonNode> performs = new ArrayList<>();
        json.readTree(response.body()).path("items").forEach(item -> {
            if (item.path("kind").asText().equals("FRIEND_PERFORM_STARTED")) performs.add(item);
        });
        return performs;
    }

    int floor() {
        return Integer.parseInt(
                directory.find(studio).orElseThrow().info().floor().value());
    }

    int slot() {
        return directory.find(studio).orElseThrow().info().slot();
    }

    @Test
    void eachEligibleFriendGetsOneLiveItemAfterCommitWhichEndsWithThePerform() throws Exception {
        var friend = user("friend");
        var muted = user("muted");
        var stranger = user("stranger");
        befriend(singer, friend);
        befriend(muted, singer);
        assertThat(http.send("PUT", "/api/me/notification-preferences", muted.cookie, "{\"friendPerform\":false}", true)
                        .statusCode())
                .isEqualTo(200);

        var item = perform();
        var pushed = pushedPerform(friend);
        assertThat(pushed.getActor().getUserId()).isEqualTo(singer.selfId);
        assertThat(pushed.getPerform())
                .isEqualTo(NotificationPerform.newBuilder()
                        .setStudioId(studio)
                        .setFloorNumber(floor())
                        .setSlot(slot())
                        .setLive(true)
                        .build());
        // Stored before the push: the REST inbox already has it.
        var rest = inbox(friend);
        assertThat(rest).hasSize(1);
        assertThat(rest.get(0).path("id").asText()).isEqualTo(pushed.getId());
        assertThat(rest.get(0).path("perform").path("live").asBoolean()).isTrue();
        assertThat(rest.get(0).path("perform").path("floor").asInt()).isEqualTo(floor());

        // The friends list shows where the singer performs.
        var friends =
                json.readTree(http.get("/api/friends", friend.cookie).body()).path("friends");
        assertThat(friends.get(0).at("/presence/performing/slot").asInt()).isEqualTo(slot());

        stop(item);
        var ended = pushedPerform(friend);
        assertThat(ended.getId()).isEqualTo(pushed.getId());
        assertThat(ended.getPerform().getLive()).isFalse();
        assertThat(inbox(friend).get(0).path("perform").path("live").asBoolean())
                .isFalse();
        // The ending push follows the start in the friend's FIFO socket queue: the others got nothing before it.
        assertThat(inbox(muted)).isEmpty();
        assertThat(inbox(stranger)).isEmpty();
        assertThat(inbox(singer)).isEmpty();
    }

    JsonNode performingOf(StudioTestClient viewer) throws Exception {
        var response = http.get("/api/friends", viewer.cookie);
        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        return json.readTree(response.body())
                .path("friends")
                .get(0)
                .path("presence")
                .path("performing");
    }

    /** #557: the friends list fetched right after the perform push shows it, inside the 5 s presence cache window. */
    @Test
    void theFriendsListFollowsThePerformOnTheFirstFetchAfterEachPush() throws Exception {
        var friend = user("friend");
        befriend(singer, friend);
        assertThat(performingOf(friend).isNull()).isTrue(); // cached: not performing

        var item = perform();
        pushedPerform(friend);
        assertThat(performingOf(friend).path("slot").asInt()).isEqualTo(slot());

        stop(item);
        assertThat(pushedPerform(friend).getPerform().getLive()).isFalse();
        assertThat(performingOf(friend).isNull()).isTrue();
    }

    /**
     * serverB I2 (FWS): the performer walks into a friend's studio mid-song while a listener stays, so playback keeps
     * the song (no now-playing change) but the world drops the stage. The alert follows the world: the friend's item
     * turns live:false and the friends row stops showing the perform.
     */
    @Test
    void thePerformerLeavingMidSongEndsTheAlertWhileTheSongPlaysOn() throws Exception {
        var friend = user("friend");
        var listener = user("listener");
        befriend(singer, friend);
        befriend(singer, listener);
        allocation.approve(applications.submit(new MemberId(friend.selfId), "친구 작업실", ""), ADMIN);
        var loaded = directory.load();
        world.tell(new WorldCommand.LoadDirectory(loaded.studios(), loaded.floors()));
        listener.send(ClientMessage.newBuilder()
                .setVisitFriendStudio(VisitFriendStudio.newBuilder().setFriendUserId(singer.selfId))
                .build());
        listener.next(ServerMessage::hasStudioEntered);

        perform();
        var live = pushedPerform(friend);
        assertThat(live.getPerform().getLive()).isTrue();
        assertThat(performingOf(friend).path("slot").asInt()).isEqualTo(slot());

        singer.send(ClientMessage.newBuilder()
                .setVisitFriendStudio(VisitFriendStudio.newBuilder().setFriendUserId(friend.selfId))
                .build());
        singer.next(ServerMessage::hasStudioEntered);

        var ended = pushedPerform(friend);
        assertThat(ended.getId()).isEqualTo(live.getId());
        assertThat(ended.getPerform().getLive()).isFalse();
        assertThat(inbox(friend).get(0).path("perform").path("live").asBoolean())
                .isFalse();
        assertThat(performingOf(friend).isNull()).isTrue();
        // The listener keeps the song: playback never saw a now-playing change, only the world dropped the stage.
        assertThat(engine.stateOf(channel).nowPlaying()).isNotNull();
    }

    @Test
    void withinThirtyMinutesANewPerformRepointsTheItemAndAfterwardsANewOneIsCreated() throws Exception {
        var friend = user("friend");
        befriend(singer, friend);
        var first = perform();
        var item = pushedPerform(friend);
        stop(first);
        pushedPerform(friend);

        var second = perform();
        var repointed = pushedPerform(friend);
        assertThat(repointed.getId()).as("no new id, so no new toast").isEqualTo(item.getId());
        assertThat(repointed.getPerform().getLive()).isTrue();
        assertThat(inbox(friend)).hasSize(1);
        stop(second);
        pushedPerform(friend);

        // The window is measured from the existing item's created_at: move it 31 minutes back.
        jdbc.update(
                "update loft.notification set created_at=created_at-interval '31 minutes' where id=?", item.getId());
        perform();
        var fresh = pushedPerform(friend);
        assertThat(fresh.getId()).isNotEqualTo(item.getId());
        assertThat(fresh.getPerform().getLive()).isTrue();
        assertThat(inbox(friend)).hasSize(2);
    }

    @Test
    void aFriendAlreadyInsideTheStudioGetsNothing() throws Exception {
        var inside = user("inside");
        var outside = user("outside");
        befriend(singer, inside);
        befriend(singer, outside);
        inside.send(ClientMessage.newBuilder()
                .setVisitFriendStudio(VisitFriendStudio.newBuilder().setFriendUserId(singer.selfId))
                .build());
        inside.next(ServerMessage::hasStudioEntered);
        perform();
        // Barrier: the outside friend's item is written by the same event as the inside friend's would be.
        pushedPerform(outside);
        assertThat(inbox(inside)).isEmpty();
    }

    @Test
    void aPerformOutsideTheSingersOwnStudioAlertsNobody() throws Exception {
        var friend = user("friend");
        befriend(singer, friend);
        var other = user("other");
        String otherStudio = allocation
                .approve(applications.submit(new MemberId(other.selfId), "남의 작업실", ""), ADMIN)
                .studioId()
                .value();
        // Published directly, as PerformStageEvents would for a stage in somebody else's studio.
        context.publishEvent(new PerformStarted(
                otherStudio,
                new com.jeeklee.loft.playback.domain.model.channel.ItemId(
                        UUID.randomUUID().toString()),
                new com.jeeklee.loft.playback.domain.model.common.MemberId(singer.selfId),
                java.time.Instant.now()));
        assertThat(inbox(friend)).isEmpty();
    }

    @Test
    void unfriendingAndBlockingMidPerformEndTheLiveItems() throws Exception {
        var leaving = user("leaving");
        var blocking = user("blocking");
        befriend(singer, leaving);
        befriend(singer, blocking);
        perform();
        pushedPerform(leaving);
        pushedPerform(blocking);

        assertThat(http.send("DELETE", "/api/friends/" + singer.selfId, leaving.cookie, null, true)
                        .statusCode())
                .isEqualTo(204);
        assertThat(pushedPerform(leaving).getPerform().getLive()).isFalse();
        assertThat(http.send("PUT", "/api/me/blocks/" + singer.selfId, blocking.cookie, null, true)
                        .statusCode())
                .isEqualTo(204);
        assertThat(pushedPerform(blocking).getPerform().getLive()).isFalse();
        assertThat(inbox(blocking).get(0).path("perform").path("live").asBoolean())
                .isFalse();
    }

    @Test
    void theBootSweepEndsEveryLiveItem() throws Exception {
        var friend = user("friend");
        befriend(singer, friend);
        perform();
        var live = pushedPerform(friend);
        assertThat(alerts.endAllLive()).isEqualTo(1);
        assertThat(pushedPerform(friend).getId()).isEqualTo(live.getId());
        assertThat(jdbc.queryForObject(
                        "select count(*) from loft.notification where kind='FRIEND_PERFORM_STARTED' and payload->>'live'='true'",
                        Integer.class))
                .isZero();
    }

    @Test
    void aBlockedListenerNeverStallsPlaybackUnderTheChannelLock() throws Exception {
        var friend = user("friend");
        befriend(singer, friend);
        var release = new CountDownLatch(1);
        var entered = new CountDownLatch(1);
        ApplicationListener<ApplicationEvent> blocker = event -> {
            if (!(event instanceof PayloadApplicationEvent<?> payload
                    && payload.getPayload() instanceof PerformStarted)) return;
            entered.countDown();
            try {
                release.await(20, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        };
        context.addApplicationListener(blocker);
        try {
            var first = perform();
            assertThat(entered.await(5, TimeUnit.SECONDS)).isTrue();
            // The listener holds the perform-event thread; playback still skips and ends the stage on time.
            stop(first);
            assertThat(engine.stateOf(channel).nowPlaying()).isNull();
            // ... while the end, queued behind the blocked listener, has not reached anyone yet.
            friend.assertNothing(m -> isPerformPush(m) && !performOf(m).getLive(), 200);
        } finally {
            release.countDown();
            context.removeApplicationListener(blocker);
        }
        // Released: the end follows.
        assertThat(performOf(friend.next(m -> isPerformPush(m) && !performOf(m).getLive()))
                        .getLive())
                .isFalse();
        assertThat(inbox(friend))
                .singleElement()
                .satisfies(item -> assertThat(item.path("perform").path("live").asBoolean())
                        .isFalse());
    }

    @Test
    void preferencesDefaultOnAndRejectAMissingValue() throws Exception {
        var me = user("prefs");
        assertThat(json.readTree(http.get("/api/me/notification-preferences", me.cookie)
                                .body())
                        .path("friendPerform")
                        .asBoolean())
                .isTrue();
        var bad = http.send("PUT", "/api/me/notification-preferences", me.cookie, "{}", true);
        assertThat(bad.statusCode()).isEqualTo(400);
        assertThat(json.readTree(bad.body()).path("code").asText()).isEqualTo("NTF-003");
        var off = http.send("PUT", "/api/me/notification-preferences", me.cookie, "{\"friendPerform\":false}", true);
        assertThat(json.readTree(off.body()).path("friendPerform").asBoolean()).isFalse();
        assertThat(json.readTree(http.get("/api/me/notification-preferences", me.cookie)
                                .body())
                        .path("friendPerform")
                        .asBoolean())
                .isFalse();
    }
}
