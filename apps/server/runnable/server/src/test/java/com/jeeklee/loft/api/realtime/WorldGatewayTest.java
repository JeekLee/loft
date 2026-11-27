package com.jeeklee.loft.api.realtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.jeeklee.loft.identity.application.event.NicknameChangedEvent;
import com.jeeklee.loft.identity.domain.model.user.UserId;
import com.jeeklee.loft.protocol.v1.ClientMessage;
import com.jeeklee.loft.protocol.v1.JoinWorld;
import com.jeeklee.loft.protocol.v1.ListFloors;
import com.jeeklee.loft.protocol.v1.RequestSnapshot;
import com.jeeklee.loft.protocol.v1.ServerMessage;
import com.jeeklee.loft.shared.support.realtime.RealtimeConnections;
import com.jeeklee.loft.shared.support.realtime.RealtimeProperties;
import com.jeeklee.loft.shared.support.realtime.RealtimeSessionAttributes;
import com.jeeklee.loft.world.application.dto.WorldMaps;
import com.jeeklee.loft.world.application.port.ParticipantProfiles;
import com.jeeklee.loft.world.domain.model.common.WorldPoint;
import com.jeeklee.loft.world.domain.model.floor.FloorId;
import com.jeeklee.loft.world.domain.model.floor.FloorInfo;
import com.jeeklee.loft.world.domain.model.floor.FloorMap;
import com.jeeklee.loft.world.domain.model.presence.Appearance;
import com.jeeklee.loft.world.domain.model.presence.Profile;
import com.jeeklee.loft.world.infrastructure.config.WorldProperties;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.socket.WebSocketSession;

/** WorldGateway over the real runtime (actor, queues, threads), with sockets and the socket registry faked. */
class WorldGatewayTest {

    @Test
    void deletionDeliveryBeforeLegacyCleanupPublishesRemovedExactlyOnce() throws Exception {
        deletionOrLogoutOrder(false, true);
    }

    @Test
    void legacyCleanupBeforeDeletionDeliveryPublishesRemovedExactlyOnce() throws Exception {
        deletionOrLogoutOrder(true, true);
    }

    @Test
    void logoutStillPublishesDisconnectedExactlyOnce() throws Exception {
        deletionOrLogoutOrder(false, false);
    }

    // Based on the independent reviewer reproduction; exercise the real transport close callback too.
    private void deletionOrLogoutOrder(boolean legacyFirst, boolean deletion) throws Exception {
        var registry = RealtimeTestConnections.inline();
        runtime.start();
        WorldGateway gateway = TestRealtimeBeans.worldGateway(
                runtime, user -> named("review"), registry, RealtimeProperties.defaults(), Clock.systemUTC());
        WebSocketSession luna = socket("review-luna", LUNA);
        WebSocketSession sol = socket("review-sol", SOL);
        when(luna.getAttributes())
                .thenReturn(Map.of(
                        RealtimeSessionAttributes.USER_ID,
                        LUNA.value(),
                        RealtimeSessionAttributes.HTTP_SESSION_ID,
                        "review-session"));
        when(luna.isOpen()).thenReturn(true);
        var handler = TestRealtimeBeans.handler(
                Clock.systemUTC(),
                registry,
                mock(com.jeeklee.loft.shared.support.security.realtime.RealtimeLoginCheck.class),
                gateway);
        org.mockito.Mockito.doAnswer(call -> {
                    handler.afterConnectionClosed(luna, call.getArgument(0));
                    return null;
                })
                .when(luna)
                .close(any());
        registry.register(luna);
        gateway.opened(luna);
        gateway.handle(luna, join());
        gateway.opened(sol);
        gateway.handle(sol, join());
        await().atMost(Duration.ofSeconds(2))
                .until(() -> to("review-sol").stream().anyMatch(ServerMessage::hasSnapshot));
        var event = new com.jeeklee.loft.identity.application.event.UserDeletedEvent(LUNA);
        if (legacyFirst) gateway.onUserDeleted(event);
        if (deletion) {
            var consumer = new com.jeeklee.loft.identity.api.event.AccountDeletedListener(
                    TestRealtimeBeans.socketLogins(registry));
            consumer.onAccountDeleted(
                    new com.jeeklee.loft.identity.api.event.AccountDeletedListener.AccountDeleted(LUNA.value()), null);
            gateway.onUserDeleted(event);
            consumer.onAccountDeleted(
                    new com.jeeklee.loft.identity.api.event.AccountDeletedListener.AccountDeleted(LUNA.value()), null);
            gateway.onUserDeleted(event);
        } else {
            var logout = new com.jeeklee.loft.identity.api.session.RealtimeLoginRevocation(
                    TestRealtimeBeans.socketLogins(registry));
            logout.onLogout("review-session");
            logout.onLogout("review-session");
        }
        gateway.closed(luna, false, true); // A late ordinary disconnect cannot replace the published removal.
        // A FIFO snapshot after every removal command is a barrier against a transient exactly-once assertion.
        long snapshots =
                to("review-sol").stream().filter(ServerMessage::hasSnapshot).count();
        gateway.handle(
                sol,
                ClientMessage.newBuilder()
                        .setRequestSnapshot(RequestSnapshot.getDefaultInstance())
                        .build());
        await().atMost(Duration.ofSeconds(2))
                .until(() -> to("review-sol").stream()
                                .filter(ServerMessage::hasSnapshot)
                                .count()
                        > snapshots);
        assertThat(to("review-sol").stream()
                        .filter(ServerMessage::hasPresenceLeft)
                        .map(message -> message.getPresenceLeft().getReason())
                        .toList())
                .containsExactly(
                        deletion
                                ? com.jeeklee.loft.protocol.v1.PresenceLeftReason.PRESENCE_LEFT_REASON_REMOVED
                                : com.jeeklee.loft.protocol.v1.PresenceLeftReason.PRESENCE_LEFT_REASON_DISCONNECTED);
    }

    static final UserId LUNA = new UserId("0190f0f0-0000-7000-8000-000000000001");
    static final UserId SOL = new UserId("0190f0f0-0000-7000-8000-000000000002");
    static final Appearance LOOK = new Appearance("a", "b", "c", "d", "e");

    private final Map<String, List<ServerMessage>> sent = new ConcurrentHashMap<>();
    private final RealtimeConnections connections = mock(RealtimeConnections.class);
    private TestWorldRealtime runtime = runtime(50);

    private TestWorldRealtime runtime(int capacity) {
        return TestRealtimeBeans.worldRuntime(
                maps(new FloorMap(
                        new FloorInfo(new FloorId("1"), 1, "test"),
                        10,
                        8,
                        32,
                        List.of(),
                        List.of(new WorldPoint(48, 48)),
                        List.of(),
                        List.of(),
                        List.of(),
                        0)),
                new WorldProperties(capacity, Duration.ofSeconds(10), 200, 1000, 10_000, Duration.ofSeconds(10)),
                (socket, message) -> sent.computeIfAbsent(socket.getId(), k -> new CopyOnWriteArrayList<>())
                        .add(message),
                socket -> {},
                Clock.systemUTC());
    }

    @AfterEach
    void stop() {
        runtime.stop();
    }

    private WorldGateway gateway(ParticipantProfiles profiles) {
        runtime.start();
        return TestRealtimeBeans.worldGateway(
                runtime, profiles, connections, RealtimeProperties.defaults(), Clock.systemUTC());
    }

    private static WebSocketSession socket(String id, UserId user) {
        WebSocketSession socket = mock(WebSocketSession.class);
        when(socket.getId()).thenReturn(id);
        when(socket.getAttributes()).thenReturn(Map.of(RealtimeSessionAttributes.USER_ID, user.value()));
        return socket;
    }

    private List<ServerMessage> to(String socket) {
        return sent.getOrDefault(socket, List.of());
    }

    private static ClientMessage join() {
        return ClientMessage.newBuilder()
                .setJoinWorld(JoinWorld.getDefaultInstance())
                .build();
    }

    private static Optional<Profile> named(String name) {
        return Optional.of(new Profile(name, "0001", LOOK));
    }

    @Test
    void snapshotRequestsAndFloorListsAreLimitedPerSocket() {
        WorldGateway gateway = gateway(user -> named("루나"));
        WebSocketSession tab = socket("tab", LUNA);
        gateway.opened(tab);
        gateway.handle(tab, join());

        for (int i = 0; i < 3; i++) {
            gateway.handle(
                    tab,
                    ClientMessage.newBuilder()
                            .setListFloors(ListFloors.getDefaultInstance())
                            .build());
            gateway.handle(
                    tab,
                    ClientMessage.newBuilder()
                            .setRequestSnapshot(RequestSnapshot.getDefaultInstance())
                            .build());
        }

        // join: PresenceJoined (own, sender included) + Snapshot + FloorsChanged; then 2 lists, 2 snapshots, 2 refusals
        await().atMost(Duration.ofSeconds(2)).until(() -> to("tab").size() == 3 + 6);
        assertThat(to("tab")).filteredOn(ServerMessage::hasFloorsChanged).hasSize(1);
        assertThat(to("tab")).filteredOn(ServerMessage::hasFloorList).hasSize(2);
        assertThat(to("tab")).filteredOn(ServerMessage::hasSnapshot).hasSize(1 + 2);
        assertThat(to("tab"))
                .filteredOn(ServerMessage::hasError)
                .extracting(m -> m.getError().getCode())
                .containsExactly("WLD-004", "WLD-004");
    }

    /** Review W5 M6: a tab the actor refused (full building) is not the user's tab, so it is never replaced. */
    @Test
    void aJoinRefusedForCapacityLeavesTheRefusedTabAloneOnTheNextTry() {
        runtime = runtime(1);
        WorldGateway gateway = gateway(user -> named("누구"));
        WebSocketSession sol = socket("sol", SOL);
        WebSocketSession first = socket("first", LUNA);
        WebSocketSession second = socket("second", LUNA);
        List.of(sol, first, second).forEach(gateway::opened);
        gateway.handle(sol, join());
        await().atMost(Duration.ofSeconds(2)).until(() -> to("sol").stream().anyMatch(ServerMessage::hasSnapshot));

        gateway.handle(first, join());
        await().atMost(Duration.ofSeconds(2)).until(() -> to("first").stream().anyMatch(ServerMessage::hasError));
        gateway.handle(second, join());
        await().atMost(Duration.ofSeconds(2)).until(() -> to("second").stream().anyMatch(ServerMessage::hasError));

        assertThat(to("first").get(0).getError().getCode()).isEqualTo("WLD-001");
        verify(connections, never()).close(eq(first), any());
    }

    @Test
    void aJoinedTabIsReplacedWith4409() {
        WorldGateway gateway = gateway(user -> named("루나"));
        WebSocketSession first = socket("first", LUNA);
        WebSocketSession second = socket("second", LUNA);
        gateway.opened(first);
        gateway.opened(second);
        gateway.handle(first, join());
        await().atMost(Duration.ofSeconds(2)).until(() -> to("first").stream().anyMatch(ServerMessage::hasSnapshot));

        gateway.handle(second, join());

        verify(connections).close(first, RealtimeConnections.REPLACED);
    }

    /**
     * Review W5 M5: a rename that commits between the join's profile read and the actor's Join used to reach the
     * actor first (ignored: not in the world yet), leaving the old name. Now the fresh profile follows the Join.
     */
    @Test
    void aRenameRacingTheJoinStillReachesThePresence() {
        AtomicInteger reads = new AtomicInteger();
        WorldGateway[] gateway = new WorldGateway[1];
        gateway[0] = gateway(user -> {
            if (reads.incrementAndGet() == 1) {
                // The join's read sees the old name; the rename commits right after it, and its listener runs
                // (and tells UpdateProfile) before the join tells Join.
                gateway[0].onNicknameChanged(new NicknameChangedEvent(LUNA, "새이름", "0001"));
                return named("옛이름");
            }
            return named("새이름");
        });
        WebSocketSession tab = socket("tab", LUNA);
        gateway[0].opened(tab);

        gateway[0].handle(tab, join());

        await().atMost(Duration.ofSeconds(2))
                .until(() -> to("tab").stream()
                        .anyMatch(m -> m.hasPresenceUpdated()
                                && m.getPresenceUpdated().getDisplayName().equals("새이름")));
    }

    /** One map as hall, floor template and studio (the world-app port shape, M4). */
    private static WorldMaps maps(FloorMap map) {
        return new WorldMaps(map, map, map);
    }
}
