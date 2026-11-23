package com.jeeklee.loft.api.realtime;

import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.protocol.v1.*;
import com.jeeklee.loft.support.IntegrationTest;
import com.jeeklee.loft.support.LoftHttp;
import com.jeeklee.loft.world.application.command.WorldCommand;
import com.jeeklee.loft.world.application.port.StudioDirectory;
import com.jeeklee.loft.world.domain.model.common.ParticipantId;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

@IntegrationTest
@ActiveProfiles("e2e")
@TestPropertySource(properties = "loft.features.perform=false")
class PerformDisabledIT {
    @LocalServerPort
    int port;

    @Autowired
    WorldRuntime world;

    @Autowired
    StudioDirectory directory;

    @Test
    void begin_and_commands_are_silent_and_voice_permissions_stay_symmetric() throws Exception {
        var loaded = directory.load();
        world.tell(new WorldCommand.LoadDirectory(loaded.studios(), loaded.floors()));
        String studio = loaded.studios().stream()
                .filter(s -> s.info().kind() == com.jeeklee.loft.world.domain.model.studio.StudioKind.PUBLIC)
                .filter(s -> s.info().slot() == 1)
                .findFirst()
                .orElseThrow()
                .studioId();
        var a = StudioTestClient.connect(port, new LoftHttp(port).devLogin("offa@example.com", "offa"));
        var b = StudioTestClient.connect(port, new LoftHttp(port).devLogin("offb@example.com", "offb"));
        try {
            a.join();
            b.join();
            a.walkTo(112, 144);
            a.entered(studio, "");
            b.walkTo(112, 144);
            b.entered(studio, "");
            a.drain();
            b.drain();
            world.begin(studio, "item", new ParticipantId(a.selfId));
            a.send(ClientMessage.newBuilder()
                    .setTalkbackHold(TalkbackHold.newBuilder().setHolding(true))
                    .build());
            a.send(ClientMessage.newBuilder()
                    .setSetTalkbackEnabled(SetTalkbackEnabled.newBuilder().setEnabled(false))
                    .build());
            a.send(ClientMessage.newBuilder()
                    .setPerformMarginReport(PerformMarginReport.newBuilder()
                            .setItemId("item")
                            .setChunks(100)
                            .setLateChunks(1)
                            .setP01MarginMs(-1000))
                    .build());
            a.send(ClientMessage.newBuilder()
                    .setRequestSnapshot(RequestSnapshot.getDefaultInstance())
                    .build());
            var baseline = a.until(ServerMessage::hasSnapshot);
            assertThat(baseline)
                    .noneMatch(
                            m -> m.hasPerformState() || m.hasError() || m.hasStageMove() || m.hasPositionCorrection());
            var hearing = a.next(ServerMessage::hasVoiceAudibleSet).getVoiceAudibleSet();
            assertThat(hearing.getAudibleParticipantIdsList()).containsExactly(b.selfId);
            assertThat(hearing.getAllowedListenerIdsList()).isEqualTo(hearing.getAudibleParticipantIdsList());
            a.listFloors();
            assertThat(a.until(ServerMessage::hasFloorList)).noneMatch(ServerMessage::hasPerformState);
        } finally {
            a.close();
            b.close();
            if (a.selfId != null) world.tell(new WorldCommand.Leave(new ParticipantId(a.selfId)));
            if (b.selfId != null) world.tell(new WorldCommand.Leave(new ParticipantId(b.selfId)));
        }
    }
}
