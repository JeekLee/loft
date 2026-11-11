package com.jeeklee.loft.api.realtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.jeeklee.loft.protocol.v1.ServerMessage;
import com.jeeklee.loft.world.application.port.AudibleSet;
import com.jeeklee.loft.world.application.port.FloorBroadcast;
import com.jeeklee.loft.world.domain.event.FloorEvent;
import com.jeeklee.loft.world.domain.event.WorldReply;
import com.jeeklee.loft.world.domain.exception.WorldErrorCode;
import com.jeeklee.loft.world.domain.model.ConnectionId;
import com.jeeklee.loft.world.domain.model.EmoteKind;
import com.jeeklee.loft.world.domain.model.FloorId;
import com.jeeklee.loft.world.domain.model.FloorInfo;
import com.jeeklee.loft.world.domain.model.FloorSnapshot;
import com.jeeklee.loft.world.domain.model.ParticipantId;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.web.socket.WebSocketSession;

/**
 * Review Focus 4: a slow client must not delay the actor or anyone else. The actor's calls only enqueue; each socket
 * drains on its own I/O thread; a socket that falls behind loses its queued floor events and gets a fresh snapshot
 * once it has caught up.
 */
class WorldOutboundTest {

    static final ParticipantId SLOW_USER = new ParticipantId("0190f0f0-0000-7000-8000-000000000001");
    static final ParticipantId FAST_USER = new ParticipantId("0190f0f0-0000-7000-8000-000000000002");
    static final FloorId FLOOR = new FloorId("1");
    static final int RESYNC_DEPTH = 32;
    static final int CLOSE_DEPTH = 64;

    private final ExecutorService io = Executors.newCachedThreadPool();
    private final Map<String, List<ServerMessage>> delivered = new ConcurrentHashMap<>();
    private final Map<String, CountDownLatch> stalls = new ConcurrentHashMap<>();
    /** Sockets whose write is blocked in its stall right now. */
    private final Set<String> blocked = ConcurrentHashMap.newKeySet();

    private final List<ConnectionId> resyncs = new CopyOnWriteArrayList<>();
    private final List<WebSocketSession> overflows = new CopyOnWriteArrayList<>();
    private final List<ConnectionId> joinRefusals = new CopyOnWriteArrayList<>();

    private final WorldOutbound outbound = new WorldOutbound(
            new WorldMessages("loft"),
            (socket, message) -> {
                CountDownLatch stall = stalls.get(socket.getId());
                if (stall != null) {
                    blocked.add(socket.getId());
                    try {
                        stall.await(); // a stalled TCP write
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    } finally {
                        blocked.remove(socket.getId());
                    }
                }
                delivered
                        .computeIfAbsent(socket.getId(), k -> new CopyOnWriteArrayList<>())
                        .add(message);
            },
            io,
            RESYNC_DEPTH,
            CLOSE_DEPTH,
            new WorldOutbound.Listener() {
                @Override
                public void resync(ParticipantId user, ConnectionId connection) {
                    resyncs.add(connection);
                }

                @Override
                public void overflow(WebSocketSession socket) {
                    overflows.add(socket);
                }

                @Override
                public void joinRefused(ParticipantId user, ConnectionId connection) {
                    joinRefusals.add(connection);
                }
            },
            false,
            true);

    @AfterEach
    void stop() {
        stalls.values().forEach(CountDownLatch::countDown);
        io.shutdownNow();
    }

    private static WebSocketSession socket(String id) {
        WebSocketSession socket = mock(WebSocketSession.class);
        when(socket.getId()).thenReturn(id);
        return socket;
    }

    /** A sequenced floor event (seq >= 1): what the resync machinery drops and the snapshot replaces. */
    private static FloorEvent stateEvent(ParticipantId user) {
        return new FloorEvent.SitState(user, null);
    }

    /**
     * Waits until {@code socket}'s first write is blocked in its stall. Without it, under load the drain task could
     * start only after the backlog had already overflowed and been purged: it would then never block, ask for a
     * snapshot at once, and ask again after another depth of drops, so the test would see two resyncs (final review
     * Minor 2, a flake in parallel builds).
     */
    private void awaitBlocked(String socket) {
        await().atMost(Duration.ofSeconds(10)).until(() -> blocked.contains(socket));
    }

    private List<ServerMessage> to(ConnectionId connection) {
        return delivered.getOrDefault(connection.value(), List.of());
    }

    @Test
    void roomBaselineQueuesStageBeforeThePlaybackObserverCanEnqueue() {
        var messages = new WorldMessages("loft");
        List<ServerMessage> wire = new java.util.ArrayList<>();
        WorldOutbound[] holder = new WorldOutbound[1];
        holder[0] = new WorldOutbound(
                messages,
                (socket, message) -> wire.add(message),
                Runnable::run,
                RESYNC_DEPTH,
                CLOSE_DEPTH,
                new WorldOutbound.Listener() {
                    @Override
                    public void resync(ParticipantId user, ConnectionId connection) {}

                    @Override
                    public void overflow(WebSocketSession socket) {}

                    @Override
                    public void baseline(ParticipantId user, ConnectionId connection) {
                        holder[0].direct(
                                connection,
                                ServerMessage.newBuilder()
                                        .setPlaybackState(
                                                com.jeeklee.loft.protocol.v1.PlaybackState.getDefaultInstance())
                                        .build());
                    }
                },
                true,
                true);
        ConnectionId to = holder[0].open(socket("stage"), FAST_USER);
        var info = new FloorInfo(FLOOR, 1, "studio");
        var snapshot = new FloorSnapshot(1, FAST_USER, info, List.of(), List.of(), null);
        var stage = new com.jeeklee.loft.world.application.port.PerformState(
                "room", 1001, "item", FAST_USER.value(), true, Set.of(), true, List.of(to));
        holder[0].roomBaseline(to, new WorldReply.Snapshot(snapshot), stage);
        assertThat(wire)
                .extracting(ServerMessage::getBodyCase)
                .containsExactly(
                        ServerMessage.BodyCase.SNAPSHOT,
                        ServerMessage.BodyCase.PERFORM_STATE,
                        ServerMessage.BodyCase.PLAYBACK_STATE);
        assertThat(wire.get(1).getScope().getStudioId()).isEqualTo("room");
        assertThat(wire.get(1).getSeq()).isZero();
    }

    @Test
    void repliesAndBroadcastsReachTheirSocketsInOrder() {
        ConnectionId a = outbound.open(socket("a"), SLOW_USER);
        ConnectionId b = outbound.open(socket("b"), FAST_USER);

        outbound.broadcast(new FloorBroadcast(FLOOR, 1, stateEvent(SLOW_USER), List.of(a, b)));
        outbound.reply(a, new WorldReply.Rejected(WorldErrorCode.RATE_LIMITED));
        outbound.broadcast(new FloorBroadcast(FLOOR, 2, stateEvent(FAST_USER), List.of(a, b)));

        await().atMost(Duration.ofSeconds(10)).until(() -> to(a).size() == 3 && to(b).size() == 2);
        assertThat(to(a)).extracting(ServerMessage::getSeq).containsExactly(1L, 0L, 2L);
        assertThat(to(b)).extracting(ServerMessage::getSeq).containsExactly(1L, 2L);
    }

    /**
     * The stall is held for the whole test, so a broadcast that waited on the stalled write would never return: the
     * loop finishing at all (within the {@link Timeout}) is the proof, not a wall-clock bound per call (final review
     * Minor 2: those failed under GC pauses and loaded parallel builds).
     */
    @Test
    @Timeout(value = 60, unit = TimeUnit.SECONDS)
    void aStalledSocketDelaysNeitherTheCallerNorOtherSockets() {
        ConnectionId slow = outbound.open(socket("slow"), SLOW_USER);
        ConnectionId fast = outbound.open(socket("fast"), FAST_USER);
        CountDownLatch stall = new CountDownLatch(1);
        stalls.put("slow", stall);

        // The actor broadcasts at its tick pace (here: bursts of 10, then the healthy socket catches up).
        for (int seq = 1; seq <= 1000; seq++) {
            outbound.broadcast(new FloorBroadcast(FLOOR, seq, stateEvent(FAST_USER), List.of(slow, fast)));
            if (seq == 1) {
                awaitBlocked("slow");
            }
            if (seq % 10 == 0) {
                int expected = seq;
                await().atMost(Duration.ofSeconds(10)).until(() -> to(fast).size() == expected);
            }
        }

        // The actor's 1000 calls never waited on the stalled write; the other socket got every event, in order.
        assertThat(stall.getCount()).isEqualTo(1); // still stalled: nothing above waited for it
        await().atMost(Duration.ofSeconds(10)).until(() -> to(fast).size() == 1000);
        assertThat(to(fast)).extracting(ServerMessage::getSeq).isSorted().doesNotHaveDuplicates();
        // The stalled socket's backlog is bounded: queued floor events were dropped, it is not closed.
        assertThat(outbound.depth(slow)).isLessThanOrEqualTo(RESYNC_DEPTH);
        assertThat(overflows).isEmpty();
        assertThat(resyncs).isEmpty();
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {false, true})
    void aSocketThatFellBehindAsksForASnapshotOnceItHasDrainedAndThenResumes(boolean redesign) {
        ConnectionId slow = outbound.open(socket("slow"), SLOW_USER);
        CountDownLatch stall = new CountDownLatch(1);
        stalls.put("slow", stall);
        for (int seq = 1; seq <= 200; seq++) {
            outbound.broadcast(new FloorBroadcast(FLOOR, seq, stateEvent(SLOW_USER), List.of(slow)));
            if (seq == 1) {
                awaitBlocked(slow.value());
            }
        }

        stall.countDown(); // the client catches up
        await().atMost(Duration.ofSeconds(10)).until(() -> resyncs.size() == 1);
        assertThat(resyncs).containsExactly(slow);
        int beforeSnapshot = to(slow).size();
        assertThat(beforeSnapshot).isLessThan(200); // the backlog was dropped, not delivered

        // Still waiting for the snapshot: floor events sequenced before it are covered by it, so they are dropped.
        outbound.broadcast(new FloorBroadcast(FLOOR, 201, stateEvent(SLOW_USER), List.of(slow)));
        var snapshot = new FloorSnapshot(201, SLOW_USER, new FloorInfo(FLOOR, 1, "hall-1f"), List.of());
        outbound.reply(slow, redesign ? new WorldReply.StudioRedesigned(snapshot) : new WorldReply.Snapshot(snapshot));
        outbound.broadcast(new FloorBroadcast(FLOOR, 202, stateEvent(SLOW_USER), List.of(slow)));

        await().atMost(Duration.ofSeconds(10)).until(() -> to(slow).size() == beforeSnapshot + 2);
        List<ServerMessage> tail = to(slow).subList(beforeSnapshot, beforeSnapshot + 2);
        assertThat(redesign ? tail.get(0).hasStudioRedesigned() : tail.get(0).hasSnapshot())
                .isTrue();
        assertThat(tail.get(1).getSeq()).isEqualTo(202);
        assertThat(resyncs).hasSize(1);
    }

    /** Falls behind and drains, so it waits for its snapshot; returns the delivered count at that point. */
    private int behindAndAwaitingSnapshot(ConnectionId slow) {
        CountDownLatch stall = new CountDownLatch(1);
        stalls.put(slow.value(), stall);
        for (int seq = 1; seq <= 200; seq++) {
            outbound.broadcast(new FloorBroadcast(FLOOR, seq, stateEvent(SLOW_USER), List.of(slow)));
            if (seq == 1) {
                awaitBlocked(slow.value());
            }
        }
        stall.countDown();
        await().atMost(Duration.ofSeconds(10)).until(() -> resyncs.size() == 1);
        return to(slow).size();
    }

    @Test
    void aResyncRefusedAsNotJoinedEndsTheWaitInsteadOfDroppingForever() {
        ConnectionId slow = outbound.open(socket("slow"), SLOW_USER);
        int before = behindAndAwaitingSnapshot(slow);

        // The actor no longer knows this connection as the user's (e.g. replaced): nothing to wait for.
        outbound.reply(slow, new WorldReply.Rejected(WorldErrorCode.NOT_JOINED));
        outbound.broadcast(new FloorBroadcast(FLOOR, 300, stateEvent(SLOW_USER), List.of(slow)));

        await().atMost(Duration.ofSeconds(10)).until(() -> to(slow).size() == before + 2);
        assertThat(to(slow).get(before + 1).getSeq()).isEqualTo(300);
    }

    @Test
    void aLostResyncRequestIsAskedAgainAfterAnotherDepthOfDroppedEvents() {
        ConnectionId slow = outbound.open(socket("slow"), SLOW_USER);
        behindAndAwaitingSnapshot(slow);

        // No snapshot comes (the request was lost): after resyncDepth more dropped floor events it asks again.
        for (int seq = 201; seq <= 200 + RESYNC_DEPTH; seq++) {
            outbound.broadcast(new FloorBroadcast(FLOOR, seq, stateEvent(SLOW_USER), List.of(slow)));
        }
        assertThat(resyncs).hasSize(1);
        outbound.broadcast(new FloorBroadcast(FLOOR, 201 + RESYNC_DEPTH, stateEvent(SLOW_USER), List.of(slow)));

        await().atMost(Duration.ofSeconds(10)).until(() -> resyncs.size() == 2);
    }

    @Test
    void everyBaselineIsReportedAfterItIsQueuedAndNothingElseIs() {
        // An I/O executor that never drains: the queue depth inside the callback shows what was offered before it.
        List<String> seen = new CopyOnWriteArrayList<>();
        WorldOutbound[] held = new WorldOutbound[1];
        held[0] = new WorldOutbound(
                new WorldMessages("loft"),
                (socket, message) -> {},
                task -> {},
                RESYNC_DEPTH,
                CLOSE_DEPTH,
                new WorldOutbound.Listener() {
                    @Override
                    public void resync(ParticipantId user, ConnectionId connection) {}

                    @Override
                    public void overflow(WebSocketSession socket) {}

                    @Override
                    public void baseline(ParticipantId user, ConnectionId connection) {
                        seen.add(user + "@" + connection + " depth " + held[0].depth(connection));
                    }
                });
        ConnectionId a = held[0].open(socket("a"), SLOW_USER);
        FloorSnapshot snapshot = new FloorSnapshot(1, SLOW_USER, new FloorInfo(FLOOR, 1, "hall-1f"), List.of());

        held[0].reply(a, new WorldReply.Rejected(WorldErrorCode.RATE_LIMITED));
        held[0].broadcast(new FloorBroadcast(FLOOR, 1, stateEvent(SLOW_USER), List.of(a)));
        held[0].reply(a, new WorldReply.Snapshot(snapshot));

        // M5 P6: playback pushes the channel state right after a baseline (Ruling R3). Only the Snapshot is reported,
        // and only once it is in the socket's queue (depth 3), so what the listener queues follows it on the wire.
        assertThat(seen).containsExactly(SLOW_USER + "@" + a + " depth 3");
        held[0].reply(a, new WorldReply.StudioRedesigned(snapshot));
        assertThat(held[0].depth(a)).isEqualTo(4);
        assertThat(seen)
                .as("redesign repairs the baseline without requesting a playback push")
                .containsExactly(SLOW_USER + "@" + a + " depth 3");
    }

    @Test
    void aJoinRefusedForCapacityIsReported() {
        ConnectionId refused = outbound.open(socket("refused"), SLOW_USER);

        outbound.reply(refused, new WorldReply.Rejected(WorldErrorCode.WORLD_FULL));
        outbound.reply(refused, new WorldReply.Rejected(WorldErrorCode.RATE_LIMITED));

        assertThat(joinRefusals).containsExactly(refused);
    }

    @Test
    void aStalledSocketWhoseDirectRepliesKeepPilingUpIsHandedToOverflowOnce() {
        WebSocketSession raw = socket("slow");
        ConnectionId slow = outbound.open(raw, SLOW_USER);
        stalls.put("slow", new CountDownLatch(1));

        for (int i = 0; i < CLOSE_DEPTH * 3; i++) {
            outbound.reply(slow, new WorldReply.Rejected(WorldErrorCode.RATE_LIMITED));
        }

        assertThat(overflows).containsExactly(raw);
        assertThat(outbound.depth(slow)).isLessThanOrEqualTo(CLOSE_DEPTH + 1);
    }

    @Test
    void openStateFollowsTheSocketAndAReplacedConnectionFollowsItsSuccessor() {
        ConnectionId first = outbound.open(socket("first"), SLOW_USER);
        assertThat(outbound.isOpen(first)).isTrue();

        ConnectionId second = outbound.open(socket("second"), SLOW_USER);
        outbound.replace(first, second);
        outbound.closed(first);
        // The second tab took over (4409): until the actor re-binds, the old connection counts as alive.
        assertThat(outbound.isOpen(first)).isTrue();

        outbound.closed(second);
        assertThat(outbound.isOpen(first)).isFalse();
        assertThat(outbound.isOpen(second)).isFalse();
        assertThat(outbound.isOpen(new ConnectionId("never"))).isFalse();

        outbound.reply(second, new WorldReply.Rejected(WorldErrorCode.NOT_JOINED)); // closed: dropped, no throw
    }

    @Test
    void theFloorsChangedHintIsHeldBackWhileStudiosAreOff() {
        ConnectionId a = outbound.open(socket("a"), SLOW_USER);

        outbound.reply(a, new WorldReply.FloorsChanged()); // Rule 11: loft.features.studios is off here
        outbound.reply(a, new WorldReply.Rejected(WorldErrorCode.RATE_LIMITED));

        await().atMost(Duration.ofSeconds(10)).until(() -> to(a).size() == 1);
        assertThat(to(a).get(0).hasError()).isTrue();
    }

    @Test
    void withStudiosOnTheFloorsChangedHintReachesTheClient() {
        WorldOutbound on = new WorldOutbound(
                new WorldMessages("loft"),
                (socket, message) -> delivered
                        .computeIfAbsent(socket.getId(), k -> new CopyOnWriteArrayList<>())
                        .add(message),
                io,
                RESYNC_DEPTH,
                CLOSE_DEPTH,
                new WorldOutbound.Listener() {
                    @Override
                    public void resync(ParticipantId user, ConnectionId connection) {}

                    @Override
                    public void overflow(WebSocketSession socket) {}
                },
                true);
        ConnectionId a = on.open(socket("a"), SLOW_USER);

        on.reply(a, new WorldReply.FloorsChanged());

        await().atMost(Duration.ofSeconds(10)).until(() -> to(a).size() == 1);
        assertThat(to(a).get(0).hasFloorsChanged()).isTrue();
        assertThat(to(a).get(0).getSeq()).isZero();
    }

    @Test
    void aMessageForAUserReachesEveryOpenSocketOfThatUserOnly() {
        ParticipantId other = new ParticipantId("0190a3b2-0000-7000-8000-00000000ffff");
        ConnectionId first = outbound.open(socket("first"), SLOW_USER);
        ConnectionId second = outbound.open(socket("second"), SLOW_USER);
        ConnectionId stranger = outbound.open(socket("stranger"), other);
        ServerMessage notice = ServerMessage.newBuilder()
                .setStudioNotice(
                        com.jeeklee.loft.protocol.v1.StudioNotice.newBuilder().setNoticeId("n"))
                .build();

        assertThat(outbound.toUser(SLOW_USER, notice)).isEqualTo(2);

        await().atMost(Duration.ofSeconds(10))
                .until(() -> to(first).size() == 1 && to(second).size() == 1);
        assertThat(to(first)).containsExactly(notice);
        assertThat(to(stranger)).isEmpty();
        outbound.closed(first);
        outbound.closed(second);
        assertThat(outbound.toUser(SLOW_USER, notice)).isZero();
    }

    @Test
    void aStudioEnteredWhileWaitingForASnapshotEndsTheWait() {
        ConnectionId slow = outbound.open(socket("slow"), SLOW_USER);
        int before = behindAndAwaitingSnapshot(slow);

        outbound.reply(
                slow,
                new WorldReply.StudioEntered(
                        STUDIO,
                        new FloorSnapshot(
                                9, SLOW_USER, new FloorInfo(FLOOR, 1, "studio"), List.of(), List.of(), STUDIO)));
        outbound.broadcast(new FloorBroadcast(
                FLOOR,
                10,
                new FloorEvent.PresenceLeft(SLOW_USER, com.jeeklee.loft.world.domain.model.LeaveReason.FLOOR_CHANGED),
                List.of(slow),
                java.util.Set.of(),
                new com.jeeklee.loft.world.application.port.RoomId("public-1")));

        await().atMost(Duration.ofSeconds(10)).until(() -> to(slow).size() == before + 2);
        assertThat(to(slow).get(before).hasStudioEntered()).isTrue();
        assertThat(to(slow).get(before + 1).getSeq()).isEqualTo(10);
    }

    // --- M3 V5: bubbles/emotes (R3) and audible sets

    @Test
    void aBubbleGoesWithSeqZeroOnlyToTheActorsRecipientsAsOneSharedMessage() {
        ConnectionId a = outbound.open(socket("a"), SLOW_USER);
        ConnectionId b = outbound.open(socket("b"), FAST_USER);
        outbound.open(socket("blocked"), BLOCKED_USER);

        outbound.broadcast(new FloorBroadcast(
                FLOOR, 0, new FloorEvent.EmoteShown(SLOW_USER, EmoteKind.CLAP), List.of(a, b), Set.of(BLOCKED_USER)));

        await().atMost(Duration.ofSeconds(10)).until(() -> to(a).size() == 1 && to(b).size() == 1);
        assertThat(to(a).get(0).getSeq()).isZero();
        assertThat(to(a).get(0)).as("built once for every recipient").isSameAs(to(b).get(0));
        assertThat(delivered).doesNotContainKey("blocked");
    }

    @Test
    void anAudibleSetGoesOnlyToItsListenersConnectionWithTheFloorScopeAndTheRadii() {
        ConnectionId listener = outbound.open(socket("listener"), SLOW_USER);
        outbound.open(socket("other"), FAST_USER);

        outbound.audibleSet(new AudibleSet(
                SLOW_USER, listener, Set.of(FAST_USER, BLOCKED_USER), Set.of(), 7, new FloorId("2"), null));

        await().atMost(Duration.ofSeconds(10)).until(() -> to(listener).size() == 1);
        ServerMessage set = to(listener).get(0);
        assertThat(set.getSeq()).isZero();
        assertThat(set.getScope().getWorldId()).isEqualTo("loft");
        assertThat(set.getScope().getFloorId()).isEqualTo("2");
        assertThat(set.getScope().getStudioId()).isEmpty();
        assertThat(set.getVoiceAudibleSet().getVersion()).isEqualTo(7);
        assertThat(set.getVoiceAudibleSet().getAllowedListenerIdsList())
                .isEqualTo(set.getVoiceAudibleSet().getAudibleParticipantIdsList());
        assertThat(set.getVoiceAudibleSet().getAudibleParticipantIdsList())
                .containsExactly(FAST_USER.value(), BLOCKED_USER.value());
        assertThat(set.getVoiceAudibleSet().getSameRoomParticipantIdsList()).isEmpty();
        assertThat(set.getVoiceAudibleSet().getFullGainRadiusPx()).isEqualTo(64);
        assertThat(set.getVoiceAudibleSet().getEnterRadiusPx()).isEqualTo(160);
        assertThat(set.getVoiceAudibleSet().getLeaveRadiusPx()).isEqualTo(192);
        assertThat(delivered).doesNotContainKey("other");
    }

    @Test
    void anAudibleSetInAStudioRoomHasTheRoomScopeAndItsSameRoomIds() {
        ConnectionId listener = outbound.open(socket("listener"), SLOW_USER);

        outbound.audibleSet(new AudibleSet(
                SLOW_USER,
                listener,
                Set.of(FAST_USER),
                Set.of(FAST_USER),
                3,
                FLOOR,
                new com.jeeklee.loft.world.application.port.RoomId("public-1")));

        await().atMost(Duration.ofSeconds(10)).until(() -> to(listener).size() == 1);
        ServerMessage set = to(listener).get(0);
        assertThat(set.getScope().getStudioId()).isEqualTo("public-1");
        assertThat(set.getScope().getFloorId()).isEmpty();
        assertThat(set.getVoiceAudibleSet().getSameRoomParticipantIdsList()).containsExactly(FAST_USER.value());
        assertThat(set.getVoiceAudibleSet().getAllowedListenerIdsList()).containsExactly(FAST_USER.value());
    }

    @Test
    void anAudibleSetFollowsTheSnapshotQueuedBeforeItAndIsNotDroppedWhileWaitingForOne() {
        ConnectionId slow = outbound.open(socket("slow"), SLOW_USER);
        int before = behindAndAwaitingSnapshot(slow);

        outbound.audibleSet(new AudibleSet(SLOW_USER, slow, Set.of(), Set.of(), 1, FLOOR, null));
        outbound.reply(
                slow,
                new WorldReply.Snapshot(
                        new FloorSnapshot(9, SLOW_USER, new FloorInfo(FLOOR, 1, "hall"), List.of(), List.of(), null)));
        outbound.audibleSet(new AudibleSet(SLOW_USER, slow, Set.of(FAST_USER), Set.of(), 2, FLOOR, null));

        await().atMost(Duration.ofSeconds(10)).until(() -> to(slow).size() == before + 3);
        assertThat(to(slow).get(before).getVoiceAudibleSet().getAllowedListenerIdsList())
                .isEmpty();
        assertThat(to(slow).subList(before, before + 3))
                .extracting(ServerMessage::getBodyCase)
                .containsExactly(
                        ServerMessage.BodyCase.VOICE_AUDIBLE_SET,
                        ServerMessage.BodyCase.SNAPSHOT,
                        ServerMessage.BodyCase.VOICE_AUDIBLE_SET);
    }

    @Test
    void withVoiceOffNoAudibleSetReachesTheWire() throws Exception {
        WorldOutbound dark = new WorldOutbound(
                new WorldMessages("loft"),
                (socket, message) -> delivered
                        .computeIfAbsent(socket.getId(), k -> new CopyOnWriteArrayList<>())
                        .add(message),
                io,
                RESYNC_DEPTH,
                CLOSE_DEPTH,
                new WorldOutbound.Listener() {
                    @Override
                    public void resync(ParticipantId user, ConnectionId connection) {}

                    @Override
                    public void overflow(WebSocketSession socket) {}
                },
                false,
                false);
        ConnectionId listener = dark.open(socket("listener"), SLOW_USER);

        dark.audibleSet(new AudibleSet(SLOW_USER, listener, Set.of(FAST_USER), Set.of(), 1, FLOOR, null));
        dark.reply(listener, new WorldReply.Rejected(WorldErrorCode.NOT_JOINED));

        await().atMost(Duration.ofSeconds(10)).until(() -> to(listener).size() == 1);
        Thread.sleep(100);
        assertThat(to(listener)).extracting(ServerMessage::getBodyCase).containsExactly(ServerMessage.BodyCase.ERROR);
    }

    static final ParticipantId BLOCKED_USER = new ParticipantId("0190f0f0-0000-7000-8000-000000000003");

    private static final com.jeeklee.loft.world.domain.model.StudioInfo STUDIO =
            new com.jeeklee.loft.world.domain.model.StudioInfo(
                    "public-1",
                    "공개 작업실 1",
                    null,
                    false,
                    FLOOR,
                    1,
                    com.jeeklee.loft.world.domain.model.StudioKind.PUBLIC);
}
