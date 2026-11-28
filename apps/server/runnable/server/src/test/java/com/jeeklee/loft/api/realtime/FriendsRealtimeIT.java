package com.jeeklee.loft.api.realtime;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jeeklee.loft.protocol.v1.*;
import com.jeeklee.loft.studio.application.service.StudioAllocationService;
import com.jeeklee.loft.studio.application.service.StudioApplicationService;
import com.jeeklee.loft.studio.application.service.StudioRegularsService;
import com.jeeklee.loft.studio.domain.model.common.MemberId;
import com.jeeklee.loft.support.IntegrationTest;
import com.jeeklee.loft.support.LoftHttp;
import com.jeeklee.loft.world.application.dto.WorldCommand;
import com.jeeklee.loft.world.application.port.StudioDirectory;
import com.jeeklee.loft.world.domain.model.common.ParticipantId;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

@IntegrationTest
@ActiveProfiles("e2e")
@TestPropertySource(properties = "loft.identity.admin-bootstrap.email=owner@example.com")
@ExtendWith(OutputCaptureExtension.class)
class FriendsRealtimeIT {
    private static final String SECRET = "friend-secret-7319";
    private static final MemberId ADMIN = new MemberId(UUID.randomUUID().toString());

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
    StudioRegularsService regulars;

    @Autowired
    ObjectMapper json;

    private final List<StudioTestClient> clients = new ArrayList<>();

    @BeforeEach
    void reload() {
        var loaded = directory.load();
        world.tell(new WorldCommand.LoadDirectory(loaded.studios(), loaded.floors()));
    }

    @AfterEach
    void leave() throws Exception {
        for (var client : clients) {
            client.close();
            if (client.selfId != null) world.tell(new WorldCommand.Leave(new ParticipantId(client.selfId)));
        }
    }

    @Test
    void restMutationsPushToEverySocketAndDeclineOnlyToTheDecliner() throws Exception {
        var a = user("requester");
        var b = user("recipient");
        var otherTab = StudioTestClient.connect(port, b.cookie);
        clients.add(otherTab); // open but not joined: it still receives hints
        request(a, b);
        assertHint(a);
        assertHint(b);
        assertHint(otherTab);
        mutate("POST", "/api/friends/requests/" + a.selfId + "/decline", b, null, 204);
        assertHint(b);
        assertHint(otherTab);
        a.assertNothing(ServerMessage::hasFriendsChanged, 250);
        mutate("DELETE", "/api/friends/requests/" + b.selfId, a, null, 204);
        assertHint(a);
        assertHint(b);
        assertHint(otherTab);
        friends(a, b);
        assertThat(list(a).path("friends")).hasSize(1);
    }

    @Test
    void cancellationInvalidatesEverySenderAndRecipientSocket() throws Exception {
        var a = user("cancelSender");
        var b = user("cancelTarget");
        var senderTab = StudioTestClient.connect(port, a.cookie);
        clients.add(senderTab);
        request(a, b);
        assertHint(a);
        assertHint(senderTab);
        assertHint(b);
        assertThat(list(a).path("sent")).hasSize(1);
        assertThat(list(b).path("received")).hasSize(1);
        mutate("DELETE", "/api/friends/requests/" + b.selfId, a, null, 204);
        assertHint(senderTab);
        assertHint(a);
        assertHint(b);
        assertThat(list(a).path("sent")).isEmpty();
        assertThat(list(b).path("received")).isEmpty();
    }

    @Test
    void connectedAwayAndDisconnectGraceAppearInTheRestListWithPrivateLocation() throws Exception {
        var viewer = user("viewer");
        var friend = user("present");
        String studio = approve(friend);
        friends(viewer, friend);
        visit(friend, viewer, ""); // viewer has no studio; no location change
        assertCode(friend, "SOC-010");
        // Join another floor and enter a room through the real authorized visit pipeline.
        visit(viewer, friend, "");
        assertThat(entered(viewer).getStudioEntered().getStudio().getStudioId()).isEqualTo(studio);
        var at = presence(friend);
        assertThat(at.path("status").asText()).isEqualTo("ONLINE");
        assertThat(at.path("floor").path("id").asText()).isEqualTo("2");
        assertThat(at.path("floor").path("number").asInt()).isEqualTo(2);
        assertThat(at.path("studio").path("id").asText()).isEqualTo(studio);
        viewer.send(ClientMessage.newBuilder()
                .setSetAway(SetAway.newBuilder().setAway(true))
                .build());
        viewer.chat("away barrier");
        viewer.next(ServerMessage::hasChatBubble);
        Thread.sleep(5100); // S1 intentionally caches presence for five seconds per viewer
        assertThat(presence(friend).path("status").asText()).isEqualTo("AWAY");
        viewer.close();
        Thread.sleep(5100); // inside the ten-second disconnect grace, past presence cache
        at = presence(friend);
        assertThat(at.path("status").asText()).isEqualTo("OFFLINE");
        assertThat(at.path("floor").isNull()).isTrue();
        assertThat(at.path("studio").isNull()).isTrue();
    }

    @Test
    void visitsAreAuthorizedAndRefusalsLeaveTheCallerInTheirOriginalRoom(CapturedOutput output) throws Exception {
        var visitor = user("visitor");
        var owner = user("host");
        var stranger = user("stranger");
        var homeless = user("homeless");
        String target = approve(owner);
        String original = approve(visitor);
        friends(visitor, owner);
        friends(visitor, homeless);
        // Owner visits visitor's studio, so room -> room is exercised for the guest later.
        visit(owner, visitor, "");
        entered(owner);
        visit(visitor, owner, "");
        assertThat(entered(visitor).getStudioEntered().getStudio().getStudioId())
                .isEqualTo(target);
        visit(visitor, stranger, "");
        assertCode(visitor, "SOC-009");
        assertRoom(visitor, target);
        visit(visitor, homeless, "");
        assertCode(visitor, "SOC-010");
        assertRoom(visitor, target);
        allocation.lock(new MemberId(visitor.selfId), SECRET);
        // The owner is already inside original; visiting from another room still checks the lock.
        friends(stranger, visitor);
        friends(stranger, owner);
        visit(stranger, owner, "");
        entered(stranger);
        visit(stranger, visitor, "");
        assertCode(stranger, "STU-002");
        assertRoom(stranger, target);
        visit(stranger, visitor, "wrong-" + SECRET);
        assertCode(stranger, "STU-003");
        assertRoom(stranger, target);
        visit(stranger, visitor, SECRET);
        assertThat(entered(stranger).getStudioEntered().getStudio().getStudioId())
                .isEqualTo(original);
        regulars.add(new MemberId(visitor.selfId), null, stranger.selfId);
        visit(stranger, owner, "");
        entered(stranger);
        visit(stranger, visitor, "");
        entered(stranger); // regular bypasses the lock
        // The studio owner enters normally, then bans the regular using the existing kick protocol.
        visitor.send(ClientMessage.newBuilder()
                .setLeaveStudio(LeaveStudio.getDefaultInstance())
                .build());
        visitor.place(
                visitor.next(ServerMessage::hasStudioExited).getStudioExited().getSnapshot());
        Thread.sleep(300); // Fresh movement budget after returning from the room.
        visitor.walkToDoor(2);
        visitor.entered(original, "");
        visitor.send(ClientMessage.newBuilder()
                .setKickFromStudio(
                        KickFromStudio.newBuilder().setUserId(stranger.selfId).setBanMinutes(10))
                .build());
        visitor.next(ServerMessage::hasKickResult);
        stranger.next(ServerMessage::hasStudioExited);
        visit(stranger, visitor, SECRET);
        assertCode(stranger, "STU-024");
        assertFloor(stranger, "2");
        assertThat(output.getAll()).doesNotContain(SECRET);
    }

    @Test
    void roomToRoomVisitUpdatesBothAllocatedSlotCounts() throws Exception {
        var guest = user("moving");
        var a = user("first");
        var b = user("second");
        String oldRoom = approve(a);
        String newRoom = approve(b);
        Thread.sleep(300); // Fresh movement budget after joining.
        a.rideTo("2");
        friends(guest, a);
        friends(guest, b);
        var occupancy = new java.util.concurrent.CopyOnWriteArrayList<String>();
        world.occupancy().subscribe((space, occupied) -> {
            if (space instanceof com.jeeklee.loft.world.application.dto.AudienceSpace.Room room) {
                String id = room.room().studioId();
                if (id.equals(oldRoom) || id.equals(newRoom)) occupancy.add(id + ":" + occupied);
            }
        });
        visit(guest, a, "");
        entered(guest);
        a.listFloors();
        assertSlot(a.next(ServerMessage::hasFloorList), oldRoom, 1);
        visit(guest, b, "");
        var transition = guest.until(m -> m.hasStudioEntered() || m.hasError());
        assertThat(transition).noneMatch(m -> m.hasFloorChanged() || m.hasStudioExited() || m.hasError());
        a.next(m -> m.hasStudioSlotUpdated()
                && m.getStudioSlotUpdated().getSlot().getStudioId().equals(oldRoom)
                && m.getStudioSlotUpdated().getSlot().getOnline() == 0);
        a.next(m -> m.hasStudioSlotUpdated()
                && m.getStudioSlotUpdated().getSlot().getStudioId().equals(newRoom)
                && m.getStudioSlotUpdated().getSlot().getOnline() == 1);
        a.listFloors();
        var floors = a.next(ServerMessage::hasFloorList);
        org.awaitility.Awaitility.await()
                .atMost(java.time.Duration.ofSeconds(5))
                .untilAsserted(() -> assertThat(occupancy)
                        .containsExactly(oldRoom + ":true", oldRoom + ":false", newRoom + ":true"));
        assertSlot(floors, oldRoom, 0);
        assertSlot(floors, newRoom, 1);
    }

    private StudioTestClient user(String name) throws Exception {
        String cookie = new LoftHttp(port).devLogin(name + "@example.com", name);
        var client = StudioTestClient.connect(port, cookie);
        client.cookie = cookie;
        clients.add(client);
        client.join();
        return client;
    }

    private String approve(StudioTestClient user) {
        var result = allocation.approve(
                applications.submit(new MemberId(user.selfId), "방" + user.selfId.substring(0, 5), ""), ADMIN);
        // Synchronous reload barrier avoids waiting for the event relay before sending a visit.
        var loaded = directory.load();
        world.tell(new WorldCommand.LoadDirectory(loaded.studios(), loaded.floors()));
        return result.studioId().value();
    }

    private void request(StudioTestClient a, StudioTestClient b) {
        mutate("POST", "/api/friends/requests", a, "{\"userId\":\"" + b.selfId + "\"}", 201);
    }

    private void friends(StudioTestClient a, StudioTestClient b) throws Exception {
        request(a, b);
        assertHint(a);
        assertHint(b);
        mutate("POST", "/api/friends/requests/" + a.selfId + "/accept", b, null, 200);
        assertHint(a);
        assertHint(b);
    }

    private void mutate(String method, String path, StudioTestClient user, String body, int status) {
        var response = new LoftHttp(port).send(method, path, user.cookie, body, true);
        assertThat(response.statusCode()).as(response.body()).isEqualTo(status);
    }

    private static void assertHint(StudioTestClient client) throws Exception {
        var message = client.next(ServerMessage::hasFriendsChanged);
        assertThat(message.getSeq()).isZero();
        assertThat(message.hasScope()).isFalse();
    }

    private JsonNode list(StudioTestClient user) throws Exception {
        var response = new LoftHttp(port).get("/api/friends", user.cookie);
        assertThat(response.statusCode()).isEqualTo(200);
        return json.readTree(response.body());
    }

    private JsonNode presence(StudioTestClient viewer) throws Exception {
        return list(viewer).path("friends").get(0).path("presence");
    }

    private static void visit(StudioTestClient me, StudioTestClient friend, String password) throws Exception {
        me.send(ClientMessage.newBuilder()
                .setVisitFriendStudio(VisitFriendStudio.newBuilder()
                        .setFriendUserId(friend.selfId)
                        .setPassword(password))
                .build());
    }

    private static ServerMessage entered(StudioTestClient user) throws Exception {
        var reply = user.next(m -> m.hasStudioEntered() || m.hasError());
        assertThat(reply.hasError()).as(reply.toString()).isFalse();
        return reply;
    }

    private static void assertCode(StudioTestClient user, String code) throws Exception {
        assertThat(user.next(ServerMessage::hasError).getError().getCode()).isEqualTo(code);
    }

    private static void assertRoom(StudioTestClient user, String studio) throws Exception {
        Thread.sleep(550); // At most two snapshot queries per socket per second.
        user.send(ClientMessage.newBuilder()
                .setRequestSnapshot(RequestSnapshot.getDefaultInstance())
                .build());
        assertThat(user.next(ServerMessage::hasSnapshot).getScope().getStudioId())
                .isEqualTo(studio);
    }

    private static void assertFloor(StudioTestClient user, String floor) throws Exception {
        Thread.sleep(550); // At most two snapshot queries per socket per second.
        user.send(ClientMessage.newBuilder()
                .setRequestSnapshot(RequestSnapshot.getDefaultInstance())
                .build());
        assertThat(user.next(ServerMessage::hasSnapshot).getScope().getFloorId())
                .isEqualTo(floor);
    }

    private static void assertSlot(ServerMessage floors, String id, int count) {
        assertThat(floors.getFloorList().getFloorsList().stream()
                        .flatMap(f -> f.getSlotsList().stream())
                        .filter(s -> s.getStudioId().equals(id))
                        .findFirst()
                        .orElseThrow()
                        .getOnline())
                .isEqualTo(count);
    }
}
