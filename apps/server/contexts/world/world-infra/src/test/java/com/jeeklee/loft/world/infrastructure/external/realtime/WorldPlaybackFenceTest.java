package com.jeeklee.loft.world.infrastructure.external.realtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.jeeklee.loft.protocol.v1.PlaybackState;
import com.jeeklee.loft.protocol.v1.ServerMessage;
import com.jeeklee.loft.world.domain.event.WorldReply;
import com.jeeklee.loft.world.domain.model.common.ParticipantId;
import com.jeeklee.loft.world.domain.model.floor.*;
import com.jeeklee.loft.world.domain.model.presence.ConnectionId;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.web.socket.WebSocketSession;

class WorldPlaybackFenceTest {
    private static final ParticipantId USER = new ParticipantId("0190a000-0000-7000-8000-0000000000aa");
    private static final ConnectionId CONNECTION = new ConnectionId("socket");
    private final List<ServerMessage> sent = new ArrayList<>();
    private final WorldOutbound outbound = new WorldOutbound(
            new WorldMessages("loft"),
            (socket, frame) -> sent.add(frame),
            Runnable::run,
            32,
            64,
            new WorldOutbound.Listener() {
                public void resync(ParticipantId user, ConnectionId connection) {}

                public void overflow(WebSocketSession socket) {}
            });
    private final ServerMessage playback = ServerMessage.newBuilder()
            .setPlaybackState(PlaybackState.getDefaultInstance())
            .build();

    @Test
    void lateStateCannotFollowANewerBaselineEvenWhenTheUserReturnsToTheSameSpace() {
        open();
        baseline("1");
        var before = java.util.Objects.requireNonNull(outbound.fence(CONNECTION));
        baseline("2");
        baseline("1");
        sent.clear();
        outbound.direct(CONNECTION, before, playback);
        assertThat(sent).isEmpty();
        outbound.direct(CONNECTION, java.util.Objects.requireNonNull(outbound.fence(CONNECTION)), playback);
        assertThat(sent).containsExactly(playback);
    }

    @Test
    void closedAndReopenedConnectionIdHasANewGeneration() {
        open();
        baseline("1");
        var before = java.util.Objects.requireNonNull(outbound.fence(CONNECTION));
        outbound.closed(CONNECTION);
        open();
        baseline("1");
        sent.clear();
        outbound.direct(CONNECTION, before, playback);
        assertThat(sent).isEmpty();
        assertThat(java.util.Objects.requireNonNull(outbound.fence(CONNECTION)).generation())
                .isNotEqualTo(before.generation());
    }

    @Test
    void aReplacedConnectionCannotReceiveItsLateReadBeforeTheActorRebinds() {
        open();
        baseline("1");
        var before = java.util.Objects.requireNonNull(outbound.fence(CONNECTION));
        outbound.replace(CONNECTION, new ConnectionId("replacement"));
        sent.clear();
        outbound.direct(CONNECTION, before, playback);
        assertThat(sent).isEmpty();
    }

    private void open() {
        var socket = mock(WebSocketSession.class);
        when(socket.getId()).thenReturn(CONNECTION.value());
        outbound.open(socket, USER);
    }

    private void baseline(String floor) {
        outbound.reply(
                CONNECTION,
                new WorldReply.Snapshot(
                        new FloorSnapshot(1, USER, new FloorInfo(new FloorId(floor), 1, "hall"), List.of())));
    }
}
