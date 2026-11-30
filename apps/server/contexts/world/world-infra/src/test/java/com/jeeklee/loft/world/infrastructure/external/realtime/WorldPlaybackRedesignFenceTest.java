package com.jeeklee.loft.world.infrastructure.external.realtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

import com.jeeklee.loft.protocol.v1.PlaybackState;
import com.jeeklee.loft.protocol.v1.ServerMessage;
import com.jeeklee.loft.world.domain.event.WorldReply;
import com.jeeklee.loft.world.domain.model.common.ParticipantId;
import com.jeeklee.loft.world.domain.model.floor.*;
import com.jeeklee.loft.world.domain.model.presence.ConnectionId;
import com.jeeklee.loft.world.domain.model.studio.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.web.socket.WebSocketSession;

/** Permanent regression derived from the independent review's real-outbound redesign probe. */
class WorldPlaybackRedesignFenceTest {
    private static final ParticipantId USER = new ParticipantId("0190a000-0000-7000-8000-0000000000aa");
    private final List<ServerMessage> sent = new ArrayList<>();
    private final AtomicInteger callbacks = new AtomicInteger();
    private final WorldOutbound outbound = new WorldOutbound(
            new WorldMessages("loft"),
            (socket, frame) -> sent.add(frame),
            Runnable::run,
            32,
            64,
            new WorldOutbound.Listener() {
                public void resync(ParticipantId user, ConnectionId connection) {}

                public void overflow(WebSocketSession socket) {}

                public void baseline(ParticipantId user, ConnectionId connection) {
                    callbacks.incrementAndGet();
                }
            });
    private final StudioInfo studio =
            new StudioInfo("room", "room", null, false, new FloorId("1"), 1, StudioKind.PUBLIC);
    private final FloorSnapshot snapshot =
            new FloorSnapshot(1, USER, new FloorInfo(new FloorId("1"), 1, "studio"), List.of(), List.of(), studio);

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void redesignPreservesPendingPlaybackWithoutSchedulingAReplacement(boolean empty) {
        var connection = enter();
        var pending = Objects.requireNonNull(outbound.fence(connection));
        outbound.reply(connection, new WorldReply.StudioRedesigned(snapshot));
        assertThat(callbacks.get()).isEqualTo(1);
        assertThat(Objects.requireNonNull(outbound.fence(connection)).epoch()).isEqualTo(pending.epoch());
        sent.clear();
        var playback = reply(empty);
        outbound.direct(connection, pending, playback);
        assertThat(sent).containsExactly(playback);
    }

    @Test
    void leavingAndReturningToTheSameStudioStillRejectsTheOldReadAfterRedesign() {
        var connection = enter();
        var pending = Objects.requireNonNull(outbound.fence(connection));
        outbound.reply(
                connection,
                new WorldReply.Snapshot(
                        new FloorSnapshot(2, USER, new FloorInfo(new FloorId("1"), 1, "hall"), List.of())));
        outbound.reply(connection, new WorldReply.StudioEntered(studio, snapshot));
        outbound.reply(connection, new WorldReply.StudioRedesigned(snapshot));
        assertThat(callbacks.get()).isEqualTo(3);
        var current = Objects.requireNonNull(outbound.fence(connection));
        assertThat(current.epoch()).isGreaterThan(pending.epoch());
        sent.clear();
        var playback = reply(false);
        outbound.direct(connection, pending, playback);
        assertThat(sent).isEmpty();
        outbound.direct(connection, current, playback);
        assertThat(sent).containsExactly(playback);
    }

    private ConnectionId enter() {
        var socket = mock(WebSocketSession.class);
        when(socket.getId()).thenReturn("socket");
        var connection = outbound.open(socket, USER);
        outbound.reply(connection, new WorldReply.StudioEntered(studio, snapshot));
        return connection;
    }

    private static ServerMessage reply(boolean empty) {
        return ServerMessage.newBuilder()
                .setPlaybackState(
                        empty
                                ? PlaybackState.getDefaultInstance()
                                : PlaybackState.newBuilder()
                                        .setChannelId("studio:room")
                                        .setVersion(7)
                                        .build())
                .build();
    }
}
