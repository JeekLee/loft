package com.jeeklee.loft.api.realtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.jeeklee.loft.identity.application.repository.UserRepository;
import com.jeeklee.loft.identity.application.service.AccountService;
import com.jeeklee.loft.identity.domain.model.user.UserId;
import com.jeeklee.loft.protocol.v1.ClientMessage;
import com.jeeklee.loft.protocol.v1.EmoteKind;
import com.jeeklee.loft.protocol.v1.JoinWorld;
import com.jeeklee.loft.protocol.v1.ListFloors;
import com.jeeklee.loft.protocol.v1.Move;
import com.jeeklee.loft.protocol.v1.Ping;
import com.jeeklee.loft.protocol.v1.PresenceLeftReason;
import com.jeeklee.loft.protocol.v1.SendChat;
import com.jeeklee.loft.protocol.v1.SendEmote;
import com.jeeklee.loft.protocol.v1.ServerMessage;
import com.jeeklee.loft.protocol.v1.SetAway;
import com.jeeklee.loft.protocol.v1.Sit;
import com.jeeklee.loft.protocol.v1.UseElevator;
import com.jeeklee.loft.shared.support.realtime.RealtimeConnections;
import com.jeeklee.loft.support.IntegrationTest;
import com.jeeklee.loft.support.LoftHttp;
import com.jeeklee.loft.world.application.dto.WorldCommand;
import com.jeeklee.loft.world.domain.model.common.ParticipantId;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.web.socket.BinaryMessage;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.WebSocketHttpHeaders;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.BinaryWebSocketHandler;

/**
 * M2 W5: the realtime adapter drives the real world actor over real sockets, with the real maps (hall-1f = floor 1,
 * floor-template = floor 2). A small capacity and a short grace keep the capacity and grace tests fast. Positions are
 * feet pixels on the framed hall (M2b): spawns (144,144) and (176,144), the elevator reachable from (80,112), bar seat
 * 52 at (272,137) reachable from (240,144). Walks go one tile per move, 300 ms apart: the movement budget (R28) holds at
 * most ~77 px and refills at ~154 px/s.
 */
@IntegrationTest
@org.junit.jupiter.api.extension.ExtendWith(com.jeeklee.loft.support.NotificationOutboxTestDelivery.class)
@ActiveProfiles("e2e")
@TestPropertySource(properties = {"loft.world.capacity=3", "loft.world.grace=1s", "loft.world.leave-grace=2s"})
class WorldRealtimeIT {

    @LocalServerPort
    int port;

    @Autowired
    UserRepository users;

    @Autowired
    AccountService accounts;

    private final List<Client> clients = new ArrayList<>();

    @Autowired
    com.jeeklee.loft.world.application.port.WorldExecution world;

    /** Everyone who joined in this test (Snapshot.self_user_id). */
    private final Set<String> joined = ConcurrentHashMap.newKeySet();

    /**
     * Empties the world deterministically (review W5 I1): every presence of this test leaves at once (no grace to
     * wait for), then a probe socket joins and asks for the floor list until nobody but the probe is on any floor,
     * and leaves at once too. The next test starts
     * with an empty building, so the small capacity never sees leftovers.
     */
    @AfterEach
    void emptyTheWorld() throws Exception {
        for (Client client : clients) {
            if (client.session.isOpen()) {
                client.session.close();
            }
        }
        joined.forEach(id -> world.tell(new WorldCommand.Leave(new ParticipantId(id))));
        // The probe must join to ask (R34: commands from a socket that has not joined never reach the actor). Its
        // Join is queued behind the Leaves above, so the building has room; then only the probe itself is online.
        Client probe = connect("probe@example.com", "프로브");
        String probeId = probe.join().getSnapshot().getSelfUserId();
        await().atMost(Duration.ofSeconds(10))
                .pollInterval(Duration.ofMillis(600))
                .until(() -> {
                    probe.send(ClientMessage.newBuilder()
                            .setListFloors(ListFloors.getDefaultInstance())
                            .build());
                    ServerMessage reply = probe.next(m -> m.hasFloorList() || m.hasError());
                    return reply.hasFloorList()
                            && reply.getFloorList().getFloorsList().stream()
                                            .mapToInt(f -> f.getOnline())
                                            .sum()
                                    == 1;
                });
        probe.session.close();
        world.tell(new WorldCommand.Leave(new ParticipantId(probeId))); // no grace left behind for the next test
    }

    @Test
    void intentionalExitLeavesAfterItsOwnGraceWithoutAway() throws Exception {
        Client a = joined("exit-a@example.com", "관찰");
        Client b = joined("exit-b@example.com", "퇴장");
        a.received.clear();
        b.session.close(new CloseStatus(4000, "leaving"));
        a.assertNothing(m -> m.hasPresenceLeft() || m.hasPresenceUpdated(), 1200);
        ServerMessage left = a.next(m -> m.hasPresenceLeft() || m.hasPresenceUpdated());
        assertThat(left.getPresenceLeft().getReason()).isEqualTo(PresenceLeftReason.PRESENCE_LEFT_REASON_DISCONNECTED);
        assertThat(left.hasPresenceLeft()).isTrue();
    }

    @Test
    void intentionalExitCanResumeSilentlyOnARealSocket() throws Exception {
        Client a = joined("resume-a@example.com", "관찰");
        String cookie = http().devLogin("resume-b@example.com", "복귀");
        Client b = connect(cookie);
        var before = b.join().getSnapshot();
        a.next(ServerMessage::hasPresenceJoined);
        b.session.close(new CloseStatus(4000, "leaving"));
        a.assertNothing(m -> m.hasPresenceLeft() || m.hasPresenceUpdated(), 250);
        Client resumed = connect(cookie);
        assertThat(resumed.join().getSnapshot().getPresencesList()).isEqualTo(before.getPresencesList());
        a.assertNothing(m -> m.hasPresenceLeft() || m.hasPresenceUpdated() || m.hasPresenceJoined(), 2200);
    }

    @Test
    void setAwayRoundTripsAsSequencedPresenceUpdates() throws Exception {
        Client a = joined("away-a@example.com", "에이");
        Client b = joined("away-b@example.com", "비이");
        long baseline = a.next(ServerMessage::hasPresenceJoined).getSeq();
        b.send(ClientMessage.newBuilder()
                .setSetAway(SetAway.newBuilder().setAway(true))
                .build());
        ServerMessage away = a.next(ServerMessage::hasPresenceUpdated);
        assertThat(away.getPresenceUpdated().getAway()).isTrue();
        assertThat(away.getScope().getFloorId()).isEqualTo("1");
        assertThat(away.getSeq()).isEqualTo(baseline + 1);
        b.send(ClientMessage.newBuilder()
                .setSetAway(SetAway.newBuilder().setAway(true))
                .build());
        b.send(ClientMessage.newBuilder()
                .setSetAway(SetAway.newBuilder().setAway(false))
                .build());
        ServerMessage back = a.next(ServerMessage::hasPresenceUpdated);
        assertThat(back.getPresenceUpdated().getAway()).isFalse();
        assertThat(back.getSeq()).isEqualTo(away.getSeq() + 1);
    }

    @Test
    void twoPeopleSeeEachOtherJoinMoveTalkEmoteAndSit() throws Exception {
        Client luna = joined("luna@example.com", "루나");
        Client sol = joined("sol@example.com", "솔라");
        String lunaId = id("luna@example.com");
        String solId = id("sol@example.com");

        ServerMessage seen = luna.next(m -> m.hasPresenceJoined());
        assertThat(seen.getPresenceJoined().getPresence().getUserId()).isEqualTo(solId);
        assertThat(seen.getPresenceJoined().getPresence().getDisplayName()).isEqualTo("솔라");
        assertThat(seen.getScope().getFloorId()).isEqualTo("1");
        assertThat(seen.getSeq()).isPositive();

        walk(luna, new int[][] {{176, 144}, {208, 144}, {240, 144}}); // to within reach of stool 52 (272,137)
        ServerMessage batch = sol.next(m -> m.hasPositionsBatch()
                && m.getPositionsBatch().getPositionsList().stream()
                        .anyMatch(p -> p.getUserId().equals(lunaId) && p.getX() == 240));
        assertThat(batch.getPositionsBatch().getPositions(0).getY()).isEqualTo(144);
        assertThat(batch.getScope().getFloorId()).isEqualTo("1");

        luna.send(ClientMessage.newBuilder()
                .setSendChat(SendChat.newBuilder().setText("  안녕  "))
                .build());
        ServerMessage bubble = sol.next(ServerMessage::hasChatBubble);
        assertThat(bubble.getChatBubble().getUserId()).isEqualTo(lunaId);
        assertThat(bubble.getChatBubble().getText()).isEqualTo("안녕");

        sol.send(ClientMessage.newBuilder()
                .setSendEmote(SendEmote.newBuilder().setKind(EmoteKind.EMOTE_KIND_HEART))
                .build());
        ServerMessage emote = luna.next(ServerMessage::hasEmote);
        assertThat(emote.getEmote().getUserId()).isEqualTo(solId);
        assertThat(emote.getEmote().getKind()).isEqualTo(EmoteKind.EMOTE_KIND_HEART);

        luna.send(ClientMessage.newBuilder()
                .setSit(Sit.newBuilder().setSeatId("52"))
                .build());
        ServerMessage sat = sol.next(ServerMessage::hasSitState);
        assertThat(sat.getSitState().getUserId()).isEqualTo(lunaId);
        assertThat(sat.getSitState().getSeatId()).isEqualTo("52");
    }

    @Test
    void theElevatorMovesSomeoneToFloorTwoAndBubblesStayOnTheirFloor() throws Exception {
        Client luna = joined("luna@example.com", "루나");
        Client sol = joined("sol@example.com", "솔라");
        luna.next(ServerMessage::hasPresenceJoined); // sol arrived

        walk(luna, new int[][] {{112, 144}, {80, 144}, {80, 112}}); // next to the elevator
        luna.send(ClientMessage.newBuilder()
                .setUseElevator(UseElevator.newBuilder().setFloorId("2"))
                .build());

        ServerMessage changed = luna.next(ServerMessage::hasFloorChanged);
        assertThat(changed.getSeq()).isZero();
        assertThat(changed.getScope().getFloorId()).isEqualTo("2");
        assertThat(changed.getFloorChanged().getSnapshot().getFloor().getMapId())
                .isEqualTo("floor-template");
        ServerMessage left = sol.next(ServerMessage::hasPresenceLeft);
        assertThat(left.getPresenceLeft().getReason()).isEqualTo(PresenceLeftReason.PRESENCE_LEFT_REASON_FLOOR_CHANGED);

        sol.send(ClientMessage.newBuilder()
                .setSendChat(SendChat.newBuilder().setText("1층에서"))
                .build());
        sol.next(ServerMessage::hasChatBubble); // the sender hears its own bubble
        luna.assertNothing(ServerMessage::hasChatBubble, 700);

        luna.send(ClientMessage.newBuilder()
                .setListFloors(ListFloors.getDefaultInstance())
                .build());
        ServerMessage floors = luna.next(ServerMessage::hasFloorList);
        assertThat(floors.getFloorList().getFloorsList())
                .extracting(f -> f.getFloorId(), f -> f.getOnline(), f -> f.getSlotsCount())
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("1", 1, 0), org.assertj.core.groups.Tuple.tuple("2", 1, 4));
    }

    @Test
    void whenTheBuildingIsFullTheNextJoinIsRefusedAndItsSocketStaysOpen() throws Exception {
        joined("a@example.com", "가가");
        joined("b@example.com", "나나");
        joined("c@example.com", "다다");

        Client fourth = connect("d@example.com", "라라");
        fourth.send(ClientMessage.newBuilder()
                .setJoinWorld(JoinWorld.getDefaultInstance())
                .build());

        ServerMessage refused = fourth.next(ServerMessage::hasError);
        assertThat(refused.getSeq()).isZero();
        assertThat(refused.getError().getCode()).isEqualTo("WLD-001");
        fourth.send(ClientMessage.newBuilder()
                .setPing(Ping.newBuilder().setClientSentAtMs(5))
                .build());
        assertThat(fourth.next(ServerMessage::hasPong).getPong().getClientSentAtMs())
                .isEqualTo(5);
    }

    /** Review Focus: two tabs never make two avatars; the second takes over without a leave/join flicker. */
    @Test
    void aSecondTabClosesTheFirstWith4409AndTakesOverThePresence() throws Exception {
        String cookie = http().devLogin("luna@example.com", "루나");
        Client firstTab = connect(cookie);
        firstTab.join();
        Client sol = joined("sol@example.com", "솔라");
        String lunaId = id("luna@example.com");

        Client secondTab = connect(cookie);
        ServerMessage snapshot = secondTab.join();

        assertThat(firstTab.nextClose()).isEqualTo(RealtimeConnections.REPLACED);
        assertThat(snapshot.getSnapshot().getPresencesList())
                .extracting(p -> p.getUserId())
                .containsOnlyOnce(lunaId);
        // No flicker for the others, also not after the grace and a periodic check.
        sol.assertNothing(
                m -> m.hasPresenceLeft()
                        || (m.hasPresenceJoined()
                                && m.getPresenceJoined()
                                        .getPresence()
                                        .getUserId()
                                        .equals(lunaId)),
                2_500);

        secondTab.send(ClientMessage.newBuilder()
                .setSendEmote(SendEmote.newBuilder().setKind(EmoteKind.EMOTE_KIND_CLAP))
                .build());
        assertThat(sol.next(ServerMessage::hasEmote).getEmote().getUserId()).isEqualTo(lunaId);
    }

    @Test
    void logoutClosesTheSocketWith4401AndThePresenceLeavesImmediatelyWithoutAway() throws Exception {
        String cookie = http().devLogin("luna@example.com", "루나");
        Client luna = connect(cookie);
        luna.join();
        Client sol = joined("sol@example.com", "솔라");

        assertThat(http().send("POST", "/api/logout", cookie, null, true).statusCode())
                .isEqualTo(204);

        assertThat(luna.nextClose()).isEqualTo(RealtimeConnections.UNAUTHENTICATED);
        ServerMessage left = sol.next(m -> m.hasPresenceLeft() || m.hasPresenceUpdated());
        assertThat(left.hasPresenceLeft()).isTrue();
        assertThat(left.getPresenceLeft().getUserId()).isEqualTo(id("luna@example.com"));
        assertThat(left.getPresenceLeft().getReason()).isEqualTo(PresenceLeftReason.PRESENCE_LEFT_REASON_DISCONNECTED);
    }

    @Test
    void deletingTheAccountRemovesThePresenceAtOnce() throws Exception {
        Client luna = joined("luna@example.com", "루나");
        Client sol = joined("sol@example.com", "솔라");
        String lunaId = id("luna@example.com");

        accounts.delete(new UserId(lunaId));

        assertThat(luna.nextClose()).isEqualTo(RealtimeConnections.UNAUTHENTICATED);
        ServerMessage left = sol.next(ServerMessage::hasPresenceLeft);
        assertThat(left.getPresenceLeft().getUserId()).isEqualTo(lunaId);
        assertThat(left.getPresenceLeft().getReason()).isEqualTo(PresenceLeftReason.PRESENCE_LEFT_REASON_REMOVED);
    }

    @Test
    void aNicknameChangeReachesTheOthersAsPresenceUpdated() throws Exception {
        String cookie = http().devLogin("luna@example.com", "루나");
        Client luna = connect(cookie);
        luna.join();
        Client sol = joined("sol@example.com", "솔라");

        assertThat(http().send("PUT", "/api/me/nickname", cookie, "{\"name\":\"루나루나\"}", true)
                        .statusCode())
                .isEqualTo(200);

        ServerMessage updated = sol.next(ServerMessage::hasPresenceUpdated);
        assertThat(updated.getPresenceUpdated().getUserId()).isEqualTo(id("luna@example.com"));
        assertThat(updated.getPresenceUpdated().getDisplayName()).isEqualTo("루나루나");
        assertThat(updated.getPresenceUpdated().getAppearance().getSkin()).isNotEmpty();
    }

    @Test
    void anAvatarChangeReachesTheOthersAsPresenceUpdated() throws Exception {
        String cookie = http().devLogin("luna@example.com", "루나");
        Client luna = connect(cookie);
        luna.join();
        Client sol = joined("sol@example.com", "솔라");

        String look = "{\"skin\":\"tone-3\",\"hairStyle\":\"bob\",\"hairColor\":\"plum\",\"outfit\":\"hoodie\","
                + "\"accessory\":\"glasses\"}";
        assertThat(http().send("PUT", "/api/me/avatar", cookie, look, true).statusCode())
                .isEqualTo(200);

        ServerMessage updated = sol.next(ServerMessage::hasPresenceUpdated);
        assertThat(updated.getPresenceUpdated().getUserId()).isEqualTo(id("luna@example.com"));
        assertThat(updated.getPresenceUpdated().getDisplayName()).isEqualTo("루나");
        assertThat(updated.getPresenceUpdated().getAppearance().getHairStyle()).isEqualTo("bob");
        assertThat(updated.getPresenceUpdated().getAppearance().getAccessory()).isEqualTo("glasses");
    }

    @Test
    void anUnspecifiedEmoteIsAnErrorAndCommandsBeforeJoiningAreRefused() throws Exception {
        Client luna = connect("luna@example.com", "루나");

        luna.send(ClientMessage.newBuilder()
                .setSendChat(SendChat.newBuilder().setText("hi"))
                .build());
        assertThat(luna.next(ServerMessage::hasError).getError().getCode()).isEqualTo("WLD-002");

        luna.join();
        luna.send(ClientMessage.newBuilder()
                .setSendEmote(SendEmote.getDefaultInstance())
                .build());
        assertThat(luna.next(ServerMessage::hasError).getError().getCode()).isEqualTo("WLD-005");
    }

    // --- helpers

    private static ClientMessage move(int x, int y, boolean moving, int inputSeq) {
        return ClientMessage.newBuilder()
                .setMove(Move.newBuilder().setX(x).setY(y).setMoving(moving).setInputSeq(inputSeq))
                .build();
    }

    /** One tile per Move, 300 ms apart (within the movement budget); waits for the last one to be accepted. */
    private static void walk(Client client, int[][] path) throws Exception {
        for (int i = 0; i < path.length; i++) {
            Thread.sleep(300);
            client.send(move(path[i][0], path[i][1], i < path.length - 1, i + 1));
        }
        Thread.sleep(150); // the next 20 Hz tick
        client.assertNothing(ServerMessage::hasPositionCorrection, 300);
    }

    private LoftHttp http() {
        return new LoftHttp(port);
    }

    private String id(String email) {
        return users.findByGoogleSubject("dev:" + email).orElseThrow().id().value();
    }

    private Client joined(String email, String name) throws Exception {
        Client client = connect(email, name);
        client.join();
        return client;
    }

    private Client connect(String email, String name) throws Exception {
        return connect(http().devLogin(email, name));
    }

    private Client connect(String cookie) throws Exception {
        Client client = new Client();
        client.session = RealtimeWebSocketITSupport.connect(port, cookie, new WebSocketHttpHeaders(), client);
        clients.add(client);
        return client;
    }

    private final class Client extends BinaryWebSocketHandler {
        private final BlockingQueue<ServerMessage> received = new LinkedBlockingQueue<>();
        private final BlockingQueue<CloseStatus> closed = new LinkedBlockingQueue<>();

        @SuppressWarnings("NullAway.Init")
        private WebSocketSession session;

        @Override
        protected void handleBinaryMessage(WebSocketSession s, BinaryMessage message) throws Exception {
            received.add(ServerMessage.parseFrom(message.getPayload()));
        }

        @Override
        public void afterConnectionClosed(WebSocketSession s, CloseStatus status) {
            closed.add(status);
        }

        void send(ClientMessage message) throws Exception {
            synchronized (this) {
                session.sendMessage(new BinaryMessage(message.toByteArray()));
            }
        }

        /** Joins and returns the Snapshot, which already contains everyone on the floor. */
        ServerMessage join() throws Exception {
            send(ClientMessage.newBuilder()
                    .setJoinWorld(JoinWorld.getDefaultInstance())
                    .build());
            ServerMessage snapshot = next(ServerMessage::hasSnapshot);
            assertThat(snapshot.getSeq()).isZero();
            assertThat(snapshot.getScope().getWorldId()).isEqualTo("loft");
            assertThat(snapshot.getScope().getFloorId()).isEqualTo("1");
            joined.add(snapshot.getSnapshot().getSelfUserId());
            return snapshot;
        }

        /** The next message matching {@code wanted} within 5 s; others are skipped. */
        ServerMessage next(Predicate<ServerMessage> wanted) throws InterruptedException {
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
            while (true) {
                long left = deadline - System.nanoTime();
                ServerMessage message = left > 0 ? received.poll(left, TimeUnit.NANOSECONDS) : null;
                assertThat(message).as("a matching server message within 5s").isNotNull();
                if (wanted.test(message)) {
                    return message;
                }
            }
        }

        void assertNothing(Predicate<ServerMessage> unwanted, long millis) throws InterruptedException {
            long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(millis);
            long left;
            while ((left = deadline - System.nanoTime()) > 0) {
                ServerMessage message = received.poll(left, TimeUnit.NANOSECONDS);
                if (message != null) {
                    assertThat(unwanted.test(message))
                            .as("unexpected %s", message.getBodyCase())
                            .isFalse();
                }
            }
        }

        CloseStatus nextClose() throws InterruptedException {
            CloseStatus status = closed.poll(5, TimeUnit.SECONDS);
            assertThat(status).as("server close within 5s").isNotNull();
            return status;
        }
    }
}
