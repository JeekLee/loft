package com.jeeklee.loft.api.realtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.jeeklee.loft.identity.domain.model.user.UserId;
import com.jeeklee.loft.protocol.v1.ClientMessage;
import com.jeeklee.loft.protocol.v1.JoinWorld;
import com.jeeklee.loft.protocol.v1.Move;
import com.jeeklee.loft.protocol.v1.ServerMessage;
import com.jeeklee.loft.shared.support.realtime.RealtimeProperties;
import com.jeeklee.loft.shared.support.realtime.RealtimeSessionAttributes;
import com.jeeklee.loft.world.application.dto.WorldMaps;
import com.jeeklee.loft.world.domain.model.common.WorldPoint;
import com.jeeklee.loft.world.domain.model.floor.FloorId;
import com.jeeklee.loft.world.domain.model.floor.FloorInfo;
import com.jeeklee.loft.world.domain.model.floor.FloorMap;
import com.jeeklee.loft.world.domain.model.presence.Appearance;
import com.jeeklee.loft.world.domain.model.presence.Profile;
import com.jeeklee.loft.world.infrastructure.config.WorldProperties;
import com.jeeklee.loft.world.infrastructure.external.realtime.WorldOutbound;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.socket.WebSocketSession;

/**
 * Review Focus 3/4 through the production wiring (review W5 I2): the real {@link WorldRealtime} (actor, mailbox,
 * ticker, I/O pool), {@link WorldOutbound} and {@link WorldGateway}, with only the socket write faked. One socket
 * stalls while the other walks; the stalled one falls behind, then gets a fresh Snapshot from the real actor and
 * continues gap-free after it; the other gets every event meanwhile; no write ever runs on the actor or ticker
 * thread.
 */
class WorldResyncWiringTest {

    static final int RESYNC_DEPTH = 8;
    static final UserId SLOW = new UserId("0190f0f0-0000-7000-8000-000000000001");
    static final UserId FAST = new UserId("0190f0f0-0000-7000-8000-000000000002");

    record Sent(String socket, ServerMessage message, String thread) {}

    private final List<Sent> sent = new CopyOnWriteArrayList<>();
    private final Map<String, CountDownLatch> stalls = new ConcurrentHashMap<>();
    private final TestWorldRealtime runtime = TestRealtimeBeans.worldRuntime(
            maps(openFloor()),
            new WorldProperties(50, Duration.ofSeconds(10), RESYNC_DEPTH, 1000, 10_000, Duration.ofSeconds(10)),
            (socket, message) -> {
                CountDownLatch stall = stalls.get(socket.getId());
                if (stall != null) {
                    try {
                        stall.await(); // a client that stopped reading
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                }
                sent.add(
                        new Sent(socket.getId(), message, Thread.currentThread().getName()));
            },
            socket -> {
                throw new AssertionError("nobody should be closed");
            },
            Clock.systemUTC());
    private final WorldGateway gateway = TestRealtimeBeans.worldGateway(
            runtime,
            user -> Optional.of(
                    new Profile("p" + user.value().substring(35), "0001", new Appearance("a", "b", "c", "d", "e"))),
            RealtimeTestConnections.inline(),
            RealtimeProperties.defaults(),
            Clock.systemUTC());

    @AfterEach
    void stop() {
        stalls.values().forEach(CountDownLatch::countDown);
        runtime.stop();
    }

    /** 10 x 8 tiles, nothing in the way. */
    private static FloorMap openFloor() {
        return new FloorMap(
                new FloorInfo(new FloorId("1"), 1, "test"),
                10,
                8,
                32,
                List.of(),
                List.of(new WorldPoint(48, 48), new WorldPoint(80, 48)),
                List.of(),
                List.of(),
                List.of(),
                0);
    }

    private static WebSocketSession socket(String id, UserId user) {
        WebSocketSession socket = mock(WebSocketSession.class);
        when(socket.getId()).thenReturn(id);
        when(socket.getAttributes()).thenReturn(Map.of(RealtimeSessionAttributes.USER_ID, user.value()));
        return socket;
    }

    private List<ServerMessage> to(String socket) {
        return sent.stream()
                .filter(s -> s.socket().equals(socket))
                .map(Sent::message)
                .toList();
    }

    @Test
    void aStalledSocketResyncsFromTheActorsSnapshotWhileTheOtherKeepsUp() throws Exception {
        runtime.start();
        WebSocketSession slow = socket("slow", SLOW);
        WebSocketSession fast = socket("fast", FAST);
        gateway.opened(slow);
        gateway.opened(fast);
        gateway.handle(
                slow,
                ClientMessage.newBuilder()
                        .setJoinWorld(JoinWorld.getDefaultInstance())
                        .build());
        await().atMost(Duration.ofSeconds(2)).until(() -> to("slow").stream().anyMatch(ServerMessage::hasSnapshot));
        gateway.handle(
                fast,
                ClientMessage.newBuilder()
                        .setJoinWorld(JoinWorld.getDefaultInstance())
                        .build());
        await().atMost(Duration.ofSeconds(2)).until(() -> to("fast").stream().anyMatch(ServerMessage::hasSnapshot));
        await().atMost(Duration.ofSeconds(2))
                .until(() -> to("slow").stream().anyMatch(ServerMessage::hasPresenceJoined));

        // The slow client stops reading; the fast one walks back and forth (one PositionsBatch per 50 ms tick).
        CountDownLatch stall = new CountDownLatch(1);
        stalls.put("slow", stall);
        int fastBefore = to("fast").size();
        walk(fast, 40);
        int fastDuringStall = to("fast").size() - fastBefore;

        stall.countDown();
        await().atMost(Duration.ofSeconds(3))
                .until(() ->
                        to("slow").stream().filter(ServerMessage::hasSnapshot).count() == 2);
        walk(fast, 10);
        Thread.sleep(200); // the last tick

        // The other socket got every floor event in order, on time, while the slow one was stalled.
        assertThat(fastDuringStall).isGreaterThan(RESYNC_DEPTH * 2);
        assertContiguousAfterBaseline(to("fast"));

        // The slow socket: what it got before the stall, then (backlog dropped) the actor's fresh Snapshot, then
        // events continuing exactly at Snapshot.seq + 1, with no gap or duplicate.
        List<ServerMessage> slowMessages = to("slow");
        int resync = indexOfNth(slowMessages, 2);
        long snapshotSeq = slowMessages.get(resync).getSnapshot().getSeq();
        assertThat(slowMessages.get(resync).getSeq()).isZero();
        assertThat(slowMessages.subList(0, resync))
                .filteredOn(m -> m.getSeq() > 0)
                .allSatisfy(m -> assertThat(m.getSeq()).isLessThanOrEqualTo(snapshotSeq));
        List<Long> after = slowMessages.subList(resync + 1, slowMessages.size()).stream()
                .filter(m -> m.getSeq() > 0)
                .map(ServerMessage::getSeq)
                .toList();
        assertThat(after).isNotEmpty();
        for (int i = 0; i < after.size(); i++) {
            assertThat(after.get(i)).isEqualTo(snapshotSeq + 1 + i);
        }
        assertThat(slowMessages.size()).isLessThan(to("fast").size()); // the backlog was dropped, not sent late

        // R19: every write ran on a world-out I/O thread, never on the actor or the ticker.
        assertThat(sent)
                .extracting(Sent::thread)
                .allSatisfy(thread -> assertThat(thread).startsWith("world-out-"));
    }

    /** Moves the fast user 1 px back and forth every 25 ms, {@code steps} times. */
    private void walk(WebSocketSession fast, int steps) throws InterruptedException {
        for (int i = 0; i < steps; i++) {
            gateway.handle(
                    fast,
                    ClientMessage.newBuilder()
                            .setMove(Move.newBuilder()
                                    .setX(80 + i % 2)
                                    .setY(48)
                                    .setMoving(true)
                                    .setInputSeq(i + 1))
                            .build());
            Thread.sleep(25);
        }
    }

    private static int indexOfNth(List<ServerMessage> messages, int nth) {
        int seen = 0;
        for (int i = 0; i < messages.size(); i++) {
            if (messages.get(i).hasSnapshot() && ++seen == nth) {
                return i;
            }
        }
        throw new AssertionError("no snapshot #" + nth);
    }

    /** Floor events after the (last) Snapshot continue at its seq + 1 without gaps. */
    private static void assertContiguousAfterBaseline(List<ServerMessage> messages) {
        AtomicReference<Long> expected = new AtomicReference<>();
        List<String> problems = new ArrayList<>();
        for (ServerMessage m : messages) {
            if (m.hasSnapshot()) {
                expected.set(m.getSnapshot().getSeq() + 1);
            } else if (m.getSeq() > 0 && expected.get() != null) {
                if (m.getSeq() != expected.get()) {
                    problems.add("expected " + expected.get() + " got " + m.getSeq());
                }
                expected.set(m.getSeq() + 1);
            }
        }
        assertThat(problems).isEmpty();
    }

    /** One map as hall, floor template and studio (the world-app port shape, M4). */
    private static WorldMaps maps(FloorMap map) {
        return new WorldMaps(map, map, map);
    }
}
