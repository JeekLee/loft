package com.jeeklee.loft.api.realtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.jeeklee.loft.identity.domain.model.user.UserId;
import com.jeeklee.loft.protocol.v1.ClientMessage;
import com.jeeklee.loft.protocol.v1.JoinWorld;
import com.jeeklee.loft.protocol.v1.Move;
import com.jeeklee.loft.protocol.v1.Ping;
import com.jeeklee.loft.protocol.v1.SendChat;
import com.jeeklee.loft.protocol.v1.ServerMessage;
import com.jeeklee.loft.shared.support.realtime.RealtimeConnections;
import com.jeeklee.loft.shared.support.realtime.RealtimeProperties;
import com.jeeklee.loft.shared.support.realtime.RealtimeSessionAttributes;
import com.jeeklee.loft.shared.support.realtime.RealtimeWebSocketHandler;
import com.jeeklee.loft.shared.support.security.realtime.RealtimeLoginCheck;
import com.jeeklee.loft.world.application.dto.WorldCommand;
import com.jeeklee.loft.world.application.dto.WorldMaps;
import com.jeeklee.loft.world.application.port.WorldMetrics;
import com.jeeklee.loft.world.domain.model.common.WorldPoint;
import com.jeeklee.loft.world.domain.model.floor.FloorId;
import com.jeeklee.loft.world.domain.model.floor.FloorInfo;
import com.jeeklee.loft.world.domain.model.floor.FloorMap;
import com.jeeklee.loft.world.domain.model.presence.Appearance;
import com.jeeklee.loft.world.domain.model.presence.Profile;
import com.jeeklee.loft.world.infrastructure.config.WorldProperties;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.util.unit.DataSize;
import org.springframework.web.socket.BinaryMessage;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.WebSocketSession;

/**
 * Final review I1 (Ruling R34): one socket cannot flood the world actor. Frames go through the real handler, gateway
 * and runtime (actor, mailbox, ticker); the actor's commands are counted through its metrics port, which runs on the
 * actor thread for every command it handles.
 */
class WorldFloodControlTest {

    static final UserId LUNA = new UserId("0190f0f0-0000-7000-8000-000000000001");
    static final int RATE = 60;
    static final int BURST = 30;

    /** A clock the test moves by hand (the gateway's budgets read it; the actor's timing does not matter here). */
    static final class TestClock extends Clock {
        private final AtomicReference<Instant> now = new AtomicReference<>(Instant.parse("2026-11-04T00:00:00Z"));

        void advance(Duration duration) {
            now.updateAndGet(instant -> instant.plus(duration));
        }

        @Override
        public Instant instant() {
            return now.get();
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }
    }

    private final TestClock clock = new TestClock();
    private final Map<String, List<ServerMessage>> sent = new ConcurrentHashMap<>();
    private final Map<String, AtomicInteger> handled = new ConcurrentHashMap<>();
    private final AtomicReference<CountDownLatch> stallMoves = new AtomicReference<>();
    private final CountDownLatch stalled = new CountDownLatch(1);
    private final RealtimeConnections connections = mock(RealtimeConnections.class);
    private final AtomicInteger profileReads = new AtomicInteger();
    private TestWorldRealtime runtime;
    private WorldGateway gateway;
    private RealtimeWebSocketHandler handler;

    private void start(int mailboxCapacity) {
        when(connections.beforeFrame(any())).thenReturn(true);
        WorldMetrics counting = command -> {
            String name = command.getClass().getSimpleName();
            CountDownLatch stall = stallMoves.get();
            if (stall != null && command instanceof WorldCommand.Move) {
                stalled.countDown();
                try {
                    stall.await();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
            handled.computeIfAbsent(name, k -> new AtomicInteger()).incrementAndGet();
            return () -> {};
        };
        runtime = TestRealtimeBeans.worldRuntime(
                maps(new FloorMap(
                        new FloorInfo(new FloorId("1"), 1, "test"),
                        40,
                        40,
                        32,
                        List.of(),
                        List.of(new WorldPoint(48, 48)),
                        List.of(),
                        List.of(),
                        List.of(),
                        0)),
                new WorldProperties(50, Duration.ofSeconds(10), 200, 1000, mailboxCapacity, Duration.ofSeconds(10)),
                (socket, message) -> sent.computeIfAbsent(socket.getId(), k -> new CopyOnWriteArrayList<>())
                        .add(message),
                socket -> {},
                Clock.systemUTC(),
                counting);
        runtime.start();
        RealtimeProperties properties = new RealtimeProperties(
                Duration.ofSeconds(5),
                DataSize.ofKilobytes(512),
                Duration.ofSeconds(60),
                RATE,
                BURST,
                Duration.ofSeconds(3));
        gateway = TestRealtimeBeans.worldGateway(
                runtime,
                user -> {
                    profileReads.incrementAndGet();
                    return Optional.of(new Profile("루나", "0001", new Appearance("a", "b", "c", "d", "e")));
                },
                connections,
                properties,
                clock);
        RealtimeLoginCheck loginCheck = mock(RealtimeLoginCheck.class);
        handler = TestRealtimeBeans.handler(clock, connections, loginCheck, gateway);
    }

    @AfterEach
    void stop() {
        CountDownLatch stall = stallMoves.get();
        if (stall != null) {
            stall.countDown();
        }
        runtime.stop();
    }

    private static WebSocketSession socket(String id) {
        WebSocketSession socket = mock(WebSocketSession.class);
        when(socket.getId()).thenReturn(id);
        when(socket.getAttributes()).thenReturn(Map.of(RealtimeSessionAttributes.USER_ID, LUNA.value()));
        return socket;
    }

    private int handled(String command) {
        AtomicInteger count = handled.get(command);
        return count == null ? 0 : count.get();
    }

    private List<String> errors(String socket) {
        return sent.getOrDefault(socket, List.of()).stream()
                .filter(ServerMessage::hasError)
                .map(m -> m.getError().getCode())
                .toList();
    }

    private void frame(WebSocketSession socket, ClientMessage message) {
        handler.handleBinaryMessage(socket, new BinaryMessage(message.toByteArray()));
    }

    private static ClientMessage join() {
        return ClientMessage.newBuilder()
                .setJoinWorld(JoinWorld.getDefaultInstance())
                .build();
    }

    private static ClientMessage move(int seq) {
        return ClientMessage.newBuilder()
                .setMove(Move.newBuilder().setX(48).setY(48).setMoving(false).setInputSeq(seq))
                .build();
    }

    private static ClientMessage ping() {
        return ClientMessage.newBuilder()
                .setPing(Ping.newBuilder().setClientSentAtMs(1))
                .build();
    }

    private WebSocketSession joined(String id) {
        WebSocketSession tab = socket(id);
        gateway.opened(tab);
        frame(tab, join());
        await().atMost(Duration.ofSeconds(10))
                .until(() -> sent.getOrDefault(id, List.of()).stream().anyMatch(ServerMessage::hasSnapshot));
        return tab;
    }

    @Test
    void aFloodOfMovesReachesTheActorOnlyUpToTheBurst() {
        start(10_000);
        WebSocketSession tab = joined("tab"); // the join frame took one token

        for (int i = 1; i <= 1_000; i++) {
            frame(tab, move(i)); // all at the same instant: no refill
        }

        await().atMost(Duration.ofSeconds(10)).until(() -> handled("Move") == BURST - 1);
        await().pollDelay(Duration.ofMillis(200)).atMost(Duration.ofSeconds(10)).until(() -> true);
        assertThat(handled("Move")).isEqualTo(BURST - 1);
        assertThat(errors("tab")).containsExactly("WLD-004"); // one notice per window, not one per dropped frame
        verify(connections, never()).close(eq(tab), any());
    }

    @Test
    void aClientAtTheBudgetIsNeverDropped() {
        start(10_000);
        WebSocketSession tab = joined("tab");

        // 20 Hz moves + a ping every second + a few extra frames: well under 60 frames/s, for 5 s
        for (int ms = 0; ms < 5_000; ms += 50) {
            clock.advance(Duration.ofMillis(50));
            frame(tab, move(ms));
            if (ms % 1_000 == 0) {
                frame(tab, ping());
            }
        }

        await().atMost(Duration.ofSeconds(10)).until(() -> handled("Move") == 100);
        assertThat(errors("tab")).isEmpty();
        verify(connections, never()).close(eq(tab), any());
    }

    @Test
    void sustainedFloodingClosesTheSocketWith1008() {
        start(10_000);
        WebSocketSession tab = joined("tab");

        // 200 frames/s for 4 s: over the budget all the time
        for (int i = 0; i < 800; i++) {
            clock.advance(Duration.ofMillis(5));
            frame(tab, move(i));
        }

        verify(connections, times(1)).close(tab, CloseStatus.POLICY_VIOLATION);
        // one WLD-004 per second of flooding before the close, never one per frame
        assertThat(errors("tab")).hasSizeBetween(1, 4).containsOnly("WLD-004");
    }

    @Test
    void aShortBurstOverTheBudgetDoesNotCloseTheSocket() {
        start(10_000);
        WebSocketSession tab = joined("tab");

        for (int round = 0; round < 3; round++) {
            for (int i = 0; i < 100; i++) {
                frame(tab, move(i)); // over the budget for an instant
            }
            clock.advance(Duration.ofSeconds(2)); // then quiet
        }

        verify(connections, never()).close(eq(tab), any());
    }

    @Test
    void joinWorldIsLimitedToOnePerSecondAndReadsTheProfileOnlyWhenAccepted() {
        start(10_000);
        WebSocketSession tab = socket("tab");
        gateway.opened(tab);

        for (int i = 0; i < 20; i++) {
            gateway.handle(tab, join()); // past the frame budget: only the join limit applies
        }
        await().atMost(Duration.ofSeconds(10)).until(() -> handled("Join") == 1);
        clock.advance(Duration.ofMillis(1_001));
        gateway.handle(tab, join());

        await().atMost(Duration.ofSeconds(10)).until(() -> handled("Join") == 2);
        assertThat(profileReads).hasValue(2);
        assertThat(errors("tab")).hasSize(19).containsOnly("WLD-004");
    }

    @Test
    void commandsFromASocketThatHasNotJoinedNeverReachTheActor() {
        start(10_000);
        WebSocketSession tab = socket("tab");
        gateway.opened(tab);

        for (int i = 0; i < 10; i++) {
            gateway.handle(tab, move(i));
        }
        gateway.handle(
                tab,
                ClientMessage.newBuilder()
                        .setSendChat(SendChat.newBuilder().setText("hi"))
                        .build());

        await().atMost(Duration.ofSeconds(10)).until(() -> errors("tab").size() == 11);
        assertThat(errors("tab")).containsOnly("WLD-002");
        assertThat(handled("Move")).isZero();
        assertThat(handled("SendChat")).isZero();
    }

    @Test
    void overlongChatIsRefusedBeforeTheActor() {
        start(10_000);
        WebSocketSession tab = joined("tab");

        gateway.handle(
                tab,
                ClientMessage.newBuilder()
                        .setSendChat(SendChat.newBuilder().setText("가".repeat(81)))
                        .build());

        await().atMost(Duration.ofSeconds(10)).until(() -> errors("tab").size() == 1);
        assertThat(errors("tab")).containsExactly("WLD-003");
        assertThat(handled("SendChat")).isZero();
    }

    @Test
    void aFullMailboxRefusesClientCommandsAndClosesTheSenderButNeverShedsTicks() throws Exception {
        start(5);
        WebSocketSession tab = joined("tab");
        CountDownLatch stall = new CountDownLatch(1);
        stallMoves.set(stall);
        gateway.handle(tab, move(0)); // the actor blocks on this one
        assertThat(stalled.await(10, TimeUnit.SECONDS)).isTrue();
        int ticksBefore = handled("Tick");

        for (int i = 1; i <= 50; i++) {
            gateway.handle(tab, move(i));
        }
        verify(connections, atLeastOnce()).close(tab, RealtimeConnections.OVERLOADED);
        await().pollDelay(Duration.ofMillis(300)).atMost(Duration.ofSeconds(10)).until(() -> true);
        int queuedWhileStalled = runtime.queuedCommands(); // ticks kept arriving past the client limit
        stall.countDown();

        await().atMost(Duration.ofSeconds(10)).until(() -> handled("Tick") > ticksBefore + 3);
        assertThat(queuedWhileStalled).isGreaterThan(5);
        assertThat(handled("Move")).isLessThanOrEqualTo(1 + 5);
    }

    /** One map as hall, floor template and studio (the world-app port shape, M4). */
    private static WorldMaps maps(FloorMap map) {
        return new WorldMaps(map, map, map);
    }
}
