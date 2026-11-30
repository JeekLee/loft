package com.jeeklee.loft.api.realtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.jeeklee.loft.identity.domain.model.user.UserId;
import com.jeeklee.loft.playback.api.realtime.*;
import com.jeeklee.loft.playback.application.service.PlaybackEngine;
import com.jeeklee.loft.playback.domain.model.channel.ChannelId;
import com.jeeklee.loft.playback.infrastructure.external.realtime.PlaybackPushes;
import com.jeeklee.loft.protocol.v1.ClientMessage;
import com.jeeklee.loft.protocol.v1.PlaybackState;
import com.jeeklee.loft.protocol.v1.RequestPlayback;
import com.jeeklee.loft.protocol.v1.ServerMessage;
import com.jeeklee.loft.shared.support.realtime.RealtimeSessionAttributes;
import com.jeeklee.loft.shared.support.realtime.RealtimeWebSocketHandler;
import com.jeeklee.loft.shared.support.security.realtime.RealtimeLoginCheck;
import com.jeeklee.loft.world.api.internal.WorldAccess;
import com.jeeklee.loft.world.application.dto.AudienceSpace;
import com.jeeklee.loft.world.domain.model.common.ParticipantId;
import com.jeeklee.loft.world.domain.model.presence.ConnectionId;
import com.jeeklee.loft.world.infrastructure.external.realtime.WorldMessages;
import com.jeeklee.loft.world.infrastructure.external.realtime.WorldOutbound;
import java.time.Clock;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.socket.BinaryMessage;
import org.springframework.web.socket.WebSocketSession;

/** Review P6 M1/M2, Ruling R37: RequestPlayback spends the inbound budget, and a failed read answers EMPTY. */
class PlaybackRequestsTest {

    private static final String LUNA = "0190a000-0000-7000-8000-0000000000aa";

    private final List<ServerMessage> sent = new CopyOnWriteArrayList<>();
    private final WorldOutbound outbound = new WorldOutbound(
            new WorldMessages("loft"),
            (socket, message) -> sent.add(message),
            Runnable::run,
            10,
            20,
            new WorldOutbound.Listener() {
                @Override
                public void resync(ParticipantId user, ConnectionId connection) {}

                @Override
                public void overflow(WebSocketSession socket) {}
            });
    private final PlaybackEngine engine = mock(PlaybackEngine.class);
    private PlaybackRequests requests;
    private com.jeeklee.loft.playback.infrastructure.scheduler.BoundedPlaybackPushExecutor executor;

    @AfterEach
    void stop() {
        if (requests != null) {
            executor.destroy();
        }
    }

    @Test
    void aStateThatCannotBeReadIsAnsweredWithTheEmptyStateNotSilence() {
        WebSocketSession socket = socket();
        requests = requests(Optional.of(AudienceSpace.HALL));
        outbound.open(socket, new ParticipantId(LUNA));
        when(engine.stateOf(ChannelId.HALL)).thenThrow(new IllegalStateException("database down"));

        requests.request(socket);

        await().atMost(Duration.ofSeconds(5)).until(() -> !sent.isEmpty());
        assertThat(sent).hasSize(1);
        assertThat(sent.get(0).getPlaybackState()).isEqualTo(PlaybackState.getDefaultInstance());
        assertThat(sent.get(0).getSeq()).isZero();
    }

    @Test
    void aRequestPlaybackOverTheSocketsInboundBudgetIsDroppedBeforeItIsServed() throws Exception {
        WorldGateway gateway = mock(WorldGateway.class);
        when(gateway.admit(any())).thenReturn(true, false);
        @SuppressWarnings("unchecked")
        Consumer<WebSocketSession> playback = mock(Consumer.class);
        var connections = RealtimeTestConnections.inline();
        RealtimeWebSocketHandler handler = TestRealtimeBeans.handler(
                Clock.systemUTC(), connections, mock(RealtimeLoginCheck.class), gateway, playback);
        WebSocketSession socket = authenticated(connections);
        BinaryMessage frame = new BinaryMessage(ClientMessage.newBuilder()
                .setRequestPlayback(RequestPlayback.getDefaultInstance())
                .build()
                .toByteArray());

        handler.handleMessage(socket, frame); // within the budget
        handler.handleMessage(socket, frame); // over it: dropped undecoded

        verify(gateway, times(2)).admit(socket);
        verify(playback, times(1)).accept(socket);
        verify(gateway, never()).handle(any(), any());
    }

    @Test
    void margin122UsesPlaybackExecutorAndSpendsTheInboundBudget() throws Exception {
        var space = new AudienceSpace.Room(new com.jeeklee.loft.world.application.dto.RoomId("public-1"));
        requests = requests(Optional.of(space));
        var thread = new java.util.concurrent.atomic.AtomicReference<String>();
        org.mockito.Mockito.doAnswer(invocation -> {
                    thread.set(Thread.currentThread().getName());
                    return null;
                })
                .when(engine)
                .reportMargin(
                        any(),
                        any(),
                        any(),
                        org.mockito.ArgumentMatchers.anyLong(),
                        org.mockito.ArgumentMatchers.anyLong(),
                        org.mockito.ArgumentMatchers.anyInt(),
                        org.mockito.ArgumentMatchers.anyInt());
        WorldGateway gateway = mock(WorldGateway.class);
        when(gateway.admit(any())).thenReturn(true, false);
        var connections = RealtimeTestConnections.inline();
        var handler = TestRealtimeBeans.handler(
                Clock.systemUTC(),
                connections,
                mock(RealtimeLoginCheck.class),
                gateway,
                session -> {},
                requests::margin);
        var report = com.jeeklee.loft.protocol.v1.PerformMarginReport.newBuilder()
                .setItemId("item")
                .setChunks(100)
                .setLateChunks(1)
                .setMinMarginMs(-10)
                .setP01MarginMs(30)
                .build();
        var frame = new BinaryMessage(ClientMessage.newBuilder()
                .setPerformMarginReport(report)
                .build()
                .toByteArray());
        var socket = authenticated(connections);
        handler.handleMessage(socket, frame);
        handler.handleMessage(socket, frame);
        await().atMost(Duration.ofSeconds(5)).until(() -> thread.get() != null);
        assertThat(thread.get()).startsWith("playback-push-");
        verify(engine)
                .reportMargin(
                        ChannelId.studio("public-1"),
                        new com.jeeklee.loft.playback.domain.model.common.MemberId(LUNA),
                        "item",
                        100,
                        1,
                        -10,
                        30);
        verify(gateway, never()).handle(any(), any());
    }

    private PlaybackRequests requests(Optional<AudienceSpace> space) {
        WorldAccess world = mock(WorldAccess.class);
        when(world.spaceOf(anyString()))
                .thenReturn(space.map(at -> new WorldAccess.Space(
                        at instanceof AudienceSpace.Room room ? room.room().studioId() : null)));
        when(world.connections(any())).thenReturn(Set.of("s1"));
        doAnswer(call -> {
                    outbound.direct(
                            new ConnectionId(call.getArgument(0)), TestRealtimeFrames.decode(call.getArgument(1)));
                    return null;
                })
                .when(world)
                .direct(anyString(), any());
        var playbackWorld = mock(com.jeeklee.loft.world.api.internal.WorldPlaybackAccess.class);
        when(playbackWorld.target(anyString(), anyString()))
                .thenAnswer(call -> new com.jeeklee.loft.world.api.internal.WorldPlaybackAccess.Target(
                        call.getArgument(0),
                        call.getArgument(1),
                        space.map(at -> at instanceof AudienceSpace.Room room
                                        ? "studio:" + room.room().studioId()
                                        : "hall")
                                .orElse(null),
                        1,
                        1));
        doAnswer(call -> {
                    var target = (com.jeeklee.loft.world.api.internal.WorldPlaybackAccess.Target) call.getArgument(0);
                    world.direct(target.connection(), call.getArgument(1));
                    return null;
                })
                .when(playbackWorld)
                .direct(any(), any());
        var audience =
                new com.jeeklee.loft.playback.infrastructure.external.world.WorldPlaybackAudience(world, playbackWorld);
        var output = new PlaybackPushes(audience, new PlaybackMessages("loft", "1"));
        executor = new com.jeeklee.loft.playback.infrastructure.scheduler.BoundedPlaybackPushExecutor(
                com.jeeklee.loft.playback.application.port.PlaybackMetrics.NONE);
        executor.afterPropertiesSet();
        return new PlaybackRequests(new com.jeeklee.loft.playback.application.service.PlaybackRealtimeService(
                engine,
                new com.jeeklee.loft.playback.application.service.PerformMarginService(engine),
                audience,
                executor,
                output));
    }

    private static WebSocketSession authenticated(
            com.jeeklee.loft.shared.support.realtime.RealtimeConnections connections) {
        var socket = socket();
        socket.getAttributes()
                .put(
                        com.jeeklee.loft.shared.support.realtime.RealtimeConnections.AUTH_TICKET,
                        connections.beginHandshake());
        socket.getAttributes().put(RealtimeSessionAttributes.FAMILY_ID, "family");
        socket.getAttributes()
                .put(
                        RealtimeSessionAttributes.EXPIRES_AT,
                        java.time.Instant.now().plusSeconds(900));
        assertThat(connections.registerAuthenticated(socket, Clock.systemUTC())).isTrue();
        return socket;
    }

    private static WebSocketSession socket() {
        WebSocketSession socket = mock(WebSocketSession.class);
        Map<String, Object> attributes = new HashMap<>();
        attributes.put(RealtimeSessionAttributes.USER_ID, new UserId(LUNA).value());
        when(socket.getId()).thenReturn("s1");
        when(socket.getAttributes()).thenReturn(attributes);
        when(socket.isOpen()).thenReturn(true);
        return socket;
    }
}
