package com.jeeklee.loft.api.realtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.jeeklee.loft.identity.domain.model.user.UserId;
import com.jeeklee.loft.protocol.v1.ClientMessage;
import com.jeeklee.loft.protocol.v1.JoinWorld;
import com.jeeklee.loft.protocol.v1.RequestSnapshot;
import com.jeeklee.loft.protocol.v1.SendChat;
import com.jeeklee.loft.protocol.v1.ServerMessage;
import com.jeeklee.loft.social.application.event.UserBlocked;
import com.jeeklee.loft.world.application.dto.WorldMaps;
import com.jeeklee.loft.world.domain.model.common.ParticipantId;
import com.jeeklee.loft.world.domain.model.common.WorldPoint;
import com.jeeklee.loft.world.domain.model.floor.FloorId;
import com.jeeklee.loft.world.domain.model.floor.FloorInfo;
import com.jeeklee.loft.world.domain.model.floor.FloorMap;
import com.jeeklee.loft.world.domain.model.presence.Appearance;
import com.jeeklee.loft.world.domain.model.presence.Profile;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Predicate;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.socket.WebSocketSession;

/**
 * M3 V5 through the production wiring: the real {@link WorldRuntime} (actor, mailbox, ticker, I/O pool), {@link
 * WorldOutbound}, {@link WorldGateway} and {@link WorldBlocks}, with only the socket write and the block store faked.
 *
 * <ul>
 *   <li>2b: after a join, a snapshot request and a reconnect, the listener's VoiceAudibleSet reaches the wire after the
 *       Snapshot it belongs to (the client resets its set version there).
 *   <li>1: the joiner's blocks are in the actor before the join, also when a block commits while the join reads them.
 * </ul>
 */
class WorldVoiceWiringTest {

    static final UserId LUNA = new UserId("0190f0f0-0000-7000-8000-000000000001");
    static final UserId SOL = new UserId("0190f0f0-0000-7000-8000-000000000002");
    static final ParticipantId LUNA_ID = new ParticipantId(LUNA.value());
    static final ParticipantId SOL_ID = new ParticipantId(SOL.value());

    private final Map<String, List<ServerMessage>> sent = new ConcurrentHashMap<>();
    private WorldRuntime runtime = runtime(true);

    private WorldRuntime runtime(boolean voice) {
        return TestRealtimeBeans.worldRuntime(
                maps(openFloor()),
                new WorldProperties(50, Duration.ofSeconds(10), 200, 1000, 10_000, Duration.ofSeconds(10)),
                (socket, message) -> sent.computeIfAbsent(socket.getId(), k -> new CopyOnWriteArrayList<>())
                        .add(message),
                socket -> {},
                Clock.systemUTC(),
                voice);
    }

    @AfterEach
    void stop() {
        runtime.stop();
    }

    private WorldGateway gateway(WorldBlocks.Source source) {
        runtime.start();
        return gateway(new WorldBlocks(runtime, source));
    }

    private WorldGateway gateway(WorldBlocks blocks) {
        return TestRealtimeBeans.worldGateway(
                runtime,
                user -> Optional.of(
                        new Profile("p" + user.value().substring(35), "0001", new Appearance("a", "b", "c", "d", "e"))),
                blocks,
                RealtimeTestConnections.inline(),
                RealtimeProperties.defaults(),
                Clock.systemUTC());
    }

    // --- 2b: order on the wire

    @Test
    void aJoinersFirstAudibleSetFollowsItsSnapshot() {
        WorldGateway gateway = gateway(user -> Set.of());
        WebSocketSession luna = socket("luna", LUNA);
        gateway.opened(luna);

        gateway.handle(luna, join());

        await().atMost(Duration.ofSeconds(3))
                .until(() -> to("luna").stream().anyMatch(ServerMessage::hasVoiceAudibleSet));
        assertThat(firstIndex("luna", ServerMessage::hasSnapshot))
                .isNotNegative()
                .isLessThan(firstIndex("luna", ServerMessage::hasVoiceAudibleSet));
    }

    @Test
    void aSnapshotRequestGetsAFreshSetAfterTheNewSnapshot() throws Exception {
        WorldGateway gateway = gateway(user -> Set.of());
        WebSocketSession luna = socket("luna", LUNA);
        gateway.opened(luna);
        gateway.handle(luna, join());
        await().atMost(Duration.ofSeconds(3))
                .until(() -> to("luna").stream().anyMatch(ServerMessage::hasVoiceAudibleSet));
        int before = to("luna").size();

        gateway.handle(
                luna,
                ClientMessage.newBuilder()
                        .setRequestSnapshot(RequestSnapshot.getDefaultInstance())
                        .build());

        await().atMost(Duration.ofSeconds(3))
                .until(() -> to("luna").subList(before, to("luna").size()).stream()
                        .anyMatch(ServerMessage::hasVoiceAudibleSet));
        List<ServerMessage> after = to("luna").subList(before, to("luna").size());
        assertThat(after.stream().filter(ServerMessage::hasSnapshot).count()).isEqualTo(1);
        assertThat(indexOf(after, ServerMessage::hasSnapshot))
                .isLessThan(indexOf(after, ServerMessage::hasVoiceAudibleSet));
    }

    @Test
    void aReconnectingSocketGetsItsSetAfterItsSnapshot() {
        WorldGateway gateway = gateway(user -> Set.of());
        WebSocketSession first = socket("first", LUNA);
        gateway.opened(first);
        gateway.handle(first, join());
        await().atMost(Duration.ofSeconds(3))
                .until(() -> to("first").stream().anyMatch(ServerMessage::hasVoiceAudibleSet));
        gateway.closed(first); // the network dropped: the grace starts

        WebSocketSession again = socket("again", LUNA);
        gateway.opened(again);
        gateway.handle(again, join());

        await().atMost(Duration.ofSeconds(3))
                .until(() -> to("again").stream().anyMatch(ServerMessage::hasVoiceAudibleSet));
        assertThat(firstIndex("again", ServerMessage::hasSnapshot))
                .isNotNegative()
                .isLessThan(firstIndex("again", ServerMessage::hasVoiceAudibleSet));
    }

    @Test
    void twoPeopleOnSpawnsHearEachOtherAndWithVoiceOffNoSetIsSent() throws Exception {
        WorldGateway gateway = gateway(user -> Set.of());
        joinBoth(gateway);
        await().atMost(Duration.ofSeconds(3)).until(() -> latestSet("luna").contains(SOL.value()));
        await().atMost(Duration.ofSeconds(3)).until(() -> latestSet("sol").contains(LUNA.value()));

        runtime.stop();
        sent.clear();
        runtime = runtime(false);
        WorldGateway dark = gateway(user -> Set.of());
        joinBoth(dark);
        await().atMost(Duration.ofSeconds(3))
                .until(() -> to("luna").stream().anyMatch(ServerMessage::hasPresenceJoined));
        Thread.sleep(500); // > two audible-set cycles
        assertThat(sent.values().stream().flatMap(List::stream)).noneMatch(ServerMessage::hasVoiceAudibleSet);
    }

    // --- 1: blocks before the join

    @Test
    void theJoinersBlocksAreInTheActorBeforeTheJoinSoNoBubbleOrSetSlipsThrough() throws Exception {
        WorldGateway gateway = gateway(user -> user.equals(LUNA_ID) ? Set.of(SOL_ID) : Set.of());
        WebSocketSession sol = socket("sol", SOL);
        gateway.opened(sol);
        gateway.handle(sol, join());
        await().atMost(Duration.ofSeconds(3)).until(() -> to("sol").stream().anyMatch(ServerMessage::hasSnapshot));

        WebSocketSession luna = socket("luna", LUNA);
        gateway.opened(luna);
        gateway.handle(luna, join());
        await().atMost(Duration.ofSeconds(3))
                .until(() -> to("sol").stream().anyMatch(ServerMessage::hasPresenceJoined));
        gateway.handle(sol, chat("hi")); // right after the join: the actor already holds luna's block

        assertBlockedFor500ms();
    }

    @Test
    void aBlockCommittedWhileTheJoinReadsTheBlocksIsNotOverwrittenByTheStaleRead() throws Exception {
        runtime.start();
        AtomicInteger reads = new AtomicInteger();
        WorldBlocks[] blocks = new WorldBlocks[1];
        blocks[0] = new WorldBlocks(runtime, user -> {
            if (!user.equals(LUNA_ID)) {
                return Set.of();
            }
            if (reads.incrementAndGet() == 1) {
                // The read returns before the block committed; its after-commit event runs before SetBlocks is told.
                blocks[0].onUserBlocked(new UserBlocked(
                        com.jeeklee.loft.social.domain.model.common.UserId.of(LUNA.value()),
                        com.jeeklee.loft.social.domain.model.common.UserId.of(SOL.value())));
                return Set.of();
            }
            return Set.of(SOL_ID);
        });
        WorldGateway gateway = gateway(blocks[0]);
        WebSocketSession sol = socket("sol", SOL);
        gateway.opened(sol);
        gateway.handle(sol, join());
        await().atMost(Duration.ofSeconds(3)).until(() -> to("sol").stream().anyMatch(ServerMessage::hasSnapshot));

        WebSocketSession luna = socket("luna", LUNA);
        gateway.opened(luna);
        gateway.handle(luna, join());
        await().atMost(Duration.ofSeconds(3)).until(() -> to("luna").stream().anyMatch(ServerMessage::hasSnapshot));
        gateway.handle(sol, chat("hi"));

        assertThat(reads).hasValue(2);
        assertBlockedFor500ms();
    }

    @Test
    void aFailedReReadAfterARacingBlockClosesTheSocketInsteadOfLeavingTheStaleSet() throws Exception {
        runtime.start();
        AtomicInteger reads = new AtomicInteger();
        WorldBlocks[] blocks = new WorldBlocks[1];
        blocks[0] = new WorldBlocks(runtime, user -> {
            if (reads.incrementAndGet() == 1) {
                blocks[0].onUserBlocked(new UserBlocked(
                        com.jeeklee.loft.social.domain.model.common.UserId.of(LUNA.value()),
                        com.jeeklee.loft.social.domain.model.common.UserId.of(SOL.value())));
                return Set.of();
            }
            throw new IllegalStateException("the block store went away");
        });
        RealtimeConnections connections = mock(RealtimeConnections.class);
        WorldGateway gateway = TestRealtimeBeans.worldGateway(
                runtime,
                user -> Optional.of(new Profile("p", "0001", new Appearance("a", "b", "c", "d", "e"))),
                blocks[0],
                connections,
                RealtimeProperties.defaults(),
                Clock.systemUTC());
        WebSocketSession luna = socket("luna", LUNA);
        gateway.opened(luna);

        gateway.handle(luna, join());

        assertThat(reads).hasValue(2);
        org.mockito.Mockito.verify(connections).close(luna, org.springframework.web.socket.CloseStatus.SERVER_ERROR);
    }

    // --- helpers

    private void assertBlockedFor500ms() throws InterruptedException {
        Thread.sleep(500); // two audible-set cycles and the bubble's delivery
        assertThat(to("luna")).noneMatch(ServerMessage::hasChatBubble);
        assertThat(to("luna"))
                .filteredOn(ServerMessage::hasVoiceAudibleSet)
                .isNotEmpty()
                .noneMatch(m ->
                        m.getVoiceAudibleSet().getAudibleParticipantIdsList().contains(SOL.value()));
        assertThat(to("sol"))
                .filteredOn(ServerMessage::hasVoiceAudibleSet)
                .noneMatch(m ->
                        m.getVoiceAudibleSet().getAudibleParticipantIdsList().contains(LUNA.value()));
    }

    private void joinBoth(WorldGateway gateway) {
        WebSocketSession luna = socket("luna", LUNA);
        WebSocketSession sol = socket("sol", SOL);
        gateway.opened(luna);
        gateway.opened(sol);
        gateway.handle(luna, join());
        await().atMost(Duration.ofSeconds(3)).until(() -> to("luna").stream().anyMatch(ServerMessage::hasSnapshot));
        gateway.handle(sol, join());
    }

    private List<String> latestSet(String socket) {
        List<ServerMessage> sets =
                to(socket).stream().filter(ServerMessage::hasVoiceAudibleSet).toList();
        return sets.isEmpty()
                ? List.of()
                : sets.get(sets.size() - 1).getVoiceAudibleSet().getAudibleParticipantIdsList();
    }

    private static ClientMessage join() {
        return ClientMessage.newBuilder()
                .setJoinWorld(JoinWorld.getDefaultInstance())
                .build();
    }

    private static ClientMessage chat(String text) {
        return ClientMessage.newBuilder()
                .setSendChat(SendChat.newBuilder().setText(text))
                .build();
    }

    private List<ServerMessage> to(String socket) {
        return List.copyOf(sent.getOrDefault(socket, List.of()));
    }

    private int firstIndex(String socket, Predicate<ServerMessage> wanted) {
        return indexOf(to(socket), wanted);
    }

    private static int indexOf(List<ServerMessage> messages, Predicate<ServerMessage> wanted) {
        for (int i = 0; i < messages.size(); i++) {
            if (wanted.test(messages.get(i))) {
                return i;
            }
        }
        return -1;
    }

    private static WebSocketSession socket(String id, UserId user) {
        WebSocketSession socket = mock(WebSocketSession.class);
        when(socket.getId()).thenReturn(id);
        when(socket.getAttributes()).thenReturn(Map.of(RealtimeSessionAttributes.USER_ID, user));
        return socket;
    }

    /** 10 x 8 tiles, nothing in the way; spawns 32 px apart. */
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

    private static WorldMaps maps(FloorMap map) {
        return new WorldMaps(map, map, map);
    }
}
