package com.jeeklee.loft.api.realtime;

import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.protocol.v1.*;
import com.jeeklee.loft.support.IntegrationTest;
import com.jeeklee.loft.support.LoftHttp;
import com.jeeklee.loft.world.application.dto.WorldCommand;
import com.jeeklee.loft.world.application.port.PerformStage;
import com.jeeklee.loft.world.application.port.StudioDirectory;
import com.jeeklee.loft.world.domain.model.common.ParticipantId;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;

/** Real sockets, mailbox and FIFO queues: stage, teleport, hearing permissions and baseline order. */
@IntegrationTest
@ActiveProfiles("e2e")
class PerformRealtimeIT {
    @LocalServerPort
    int port;

    @Autowired
    com.jeeklee.loft.world.application.port.WorldExecution world;

    @Autowired
    PerformStage stage;

    @Autowired
    StudioDirectory directory;

    final List<StudioTestClient> clients = new ArrayList<>();

    @SuppressWarnings("NullAway.Init")
    String studio;

    @BeforeEach
    void directory() {
        var loaded = directory.load();
        world.tell(new WorldCommand.LoadDirectory(loaded.studios(), loaded.floors()));
        studio = loaded.studios().stream()
                .filter(s -> s.info().kind() == com.jeeklee.loft.world.domain.model.studio.StudioKind.PUBLIC)
                .filter(s -> s.info().slot() == 1)
                .findFirst()
                .orElseThrow()
                .studioId();
    }

    @AfterEach
    void cleanup() throws Exception {
        for (var client : clients) {
            client.close();
            world.tell(new WorldCommand.Leave(new ParticipantId(client.selfId)));
        }
    }

    StudioTestClient room(String name) throws Exception {
        String cookie = new LoftHttp(port).devLogin(name + "@example.com", name);
        var client = StudioTestClient.connect(port, cookie);
        client.cookie = cookie;
        clients.add(client);
        client.join();
        client.walkTo(112, 144);
        client.entered(studio, "");
        // The very next wire message must be stage state (playback's baseline response is asynchronous).
        ServerMessage next = client.until(m -> true).getFirst();
        assertThat(next.hasPerformState()).isTrue();
        assertThat(next.getSeq()).isZero();
        assertThat(next.getScope().getStudioId()).isEqualTo(studio);
        return client;
    }

    @Test
    void stage_and_talkback_are_scoped_and_asymmetric_and_end_returns_the_performer() throws Exception {
        var a = room("performer");
        var b = room("listenerb");
        var c = room("listenerc");
        int savedX = a.x, savedY = a.y;
        a.drain();
        b.drain();
        c.drain();
        stage.begin(studio, "item", new ParticipantId(a.selfId));
        var moved = a.next(ServerMessage::hasStageMove);
        assertThat(moved.getSeq()).isZero();
        assertThat(moved.getStageMove().getX()).isBetween(224, 287);
        assertThat(moved.getStageMove().getY()).isBetween(64, 223);
        var state = a.next(m ->
                        m.hasPerformState() && m.getPerformState().getItemId().equals("item"))
                .getPerformState();
        assertThat(b.next(m -> m.hasPerformState()
                                && m.getPerformState().getItemId().equals("item"))
                        .getPerformState())
                .isEqualTo(state);
        assertThat(c.next(m -> m.hasPerformState()
                                && m.getPerformState().getItemId().equals("item"))
                        .getPerformState())
                .isEqualTo(state);
        var position = b
                .next(m -> m.hasPositionsBatch()
                        && m.getPositionsBatch().getPositionsList().stream()
                                .anyMatch(p -> p.getUserId().equals(a.selfId)))
                .getPositionsBatch()
                .getPositionsList()
                .stream()
                .filter(p -> p.getUserId().equals(a.selfId))
                .findFirst()
                .orElseThrow();
        assertThat(position.getX()).isBetween(224, 287);
        assertThat(position.getY()).isBetween(64, 223);
        var ah = a.next(m -> m.hasVoiceAudibleSet() && m.getVoiceAudibleSet().getAllowedListenerIdsCount() == 2)
                .getVoiceAudibleSet();
        assertThat(ah.getAudibleParticipantIdsList()).isEmpty();
        assertThat(ah.getAllowedListenerIdsList()).containsExactlyInAnyOrder(b.selfId, c.selfId);
        var bh = b.next(m -> m.hasVoiceAudibleSet() && m.getVoiceAudibleSet().getAudibleParticipantIdsCount() == 2)
                .getVoiceAudibleSet();
        assertThat(bh.getAudibleParticipantIdsList()).containsExactlyInAnyOrder(a.selfId, c.selfId);
        assertThat(bh.getAllowedListenerIdsList()).containsExactly(c.selfId);
        b.send(ClientMessage.newBuilder()
                .setTalkbackHold(TalkbackHold.newBuilder().setHolding(true))
                .build());
        assertThat(a.next(m -> m.hasVoiceAudibleSet() && m.getVoiceAudibleSet().getAudibleParticipantIdsCount() == 1)
                        .getVoiceAudibleSet()
                        .getAudibleParticipantIdsList())
                .containsExactly(b.selfId);
        assertThat(b.next(m -> m.hasVoiceAudibleSet() && m.getVoiceAudibleSet().getAllowedListenerIdsCount() == 2)
                        .getVoiceAudibleSet()
                        .getAllowedListenerIdsList())
                .containsExactlyInAnyOrder(a.selfId, c.selfId);
        var d = room("late");
        // room() asserted StudioEntered immediately followed by current stage; request a new baseline to inspect it.
        d.send(ClientMessage.newBuilder()
                .setRequestSnapshot(RequestSnapshot.getDefaultInstance())
                .build());
        d.next(ServerMessage::hasSnapshot);
        var late = d.until(m -> true).getFirst();
        assertThat(late.hasPerformState()).isTrue();
        assertThat(late.getPerformState().getItemId()).isEqualTo("item");
        assertThat(late.getPerformState().getTalkbackUserIdsList()).containsExactly(b.selfId);
        a.close();
        assertThat(b.next(m -> m.hasPerformState() && !m.getPerformState().getPerformerConnected())
                        .getPerformState()
                        .getItemId())
                .isEqualTo("item");
        var resumed = StudioTestClient.connect(port, a.cookie);
        clients.add(resumed);
        resumed.send(ClientMessage.newBuilder()
                .setJoinWorld(JoinWorld.getDefaultInstance())
                .build());
        var resumedBaseline =
                resumed.next(ServerMessage::hasStudioEntered).getStudioEntered().getSnapshot();
        resumed.place(resumedBaseline);
        var resumedState = resumed.until(m -> true).getFirst();
        assertThat(resumedState.hasPerformState()).isTrue();
        assertThat(resumedState.getPerformState().getPerformerConnected()).isTrue();
        assertThat(resumed.x).isEqualTo(position.getX());
        assertThat(resumed.y).isEqualTo(position.getY());

        stage.end(studio, "item");
        var returned = resumed.next(ServerMessage::hasStageMove).getStageMove();
        assertThat(returned.getX()).isEqualTo(savedX);
        assertThat(returned.getY()).isEqualTo(savedY);
        var ended = resumed.next(
                m -> m.hasPerformState() && m.getPerformState().getItemId().isEmpty());
        assertThat(ended.getPerformState().getVersion()).isGreaterThan(state.getVersion());
        resumed.send(ClientMessage.newBuilder()
                .setRequestSnapshot(RequestSnapshot.getDefaultInstance())
                .build());
        var back = resumed.next(ServerMessage::hasSnapshot).getSnapshot().getPresencesList().stream()
                .filter(p -> p.getUserId().equals(a.selfId))
                .findFirst()
                .orElseThrow();
        assertThat(back.getX()).isEqualTo(savedX);
        assertThat(back.getY()).isEqualTo(savedY);
    }
}
