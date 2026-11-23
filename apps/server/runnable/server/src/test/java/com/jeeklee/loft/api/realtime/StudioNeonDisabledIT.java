package com.jeeklee.loft.api.realtime;

import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.protocol.v1.ClientMessage;
import com.jeeklee.loft.protocol.v1.RequestSnapshot;
import com.jeeklee.loft.protocol.v1.ServerMessage;
import com.jeeklee.loft.support.IntegrationTest;
import com.jeeklee.loft.support.LoftHttp;
import com.jeeklee.loft.world.application.command.WorldCommand;
import com.jeeklee.loft.world.application.port.StudioDirectory;
import com.jeeklee.loft.world.domain.model.studio.NeonSign;
import com.jeeklee.loft.world.domain.model.common.ParticipantId;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

@IntegrationTest
@ActiveProfiles("e2e")
@TestPropertySource(
        properties = {"loft.identity.admin-bootstrap.email=owner@example.com", "loft.features.studio-neon=false"})
class StudioNeonDisabledIT {
    @LocalServerPort
    int port;

    @Autowired
    WorldRuntime world;

    @Autowired
    StudioDirectory directory;

    @Test
    void disabledFeedCannotBroadcastOrPopulateSnapshot() throws Exception {
        var loaded = directory.load();
        world.tell(new WorldCommand.LoadDirectory(loaded.studios(), loaded.floors()));
        var cookie = new LoftHttp(port).devLogin("neon-off@example.com", "네온꺼짐");
        var client = StudioTestClient.connect(port, cookie);
        try {
            client.join();
            world.set("public-1", NeonSign.LIVE);
            client.send(ClientMessage.newBuilder()
                    .setRequestSnapshot(RequestSnapshot.getDefaultInstance())
                    .build());
            List<ServerMessage> seen = new ArrayList<>();
            var snapshot = client.next(m -> {
                seen.add(m);
                return m.hasSnapshot();
            });
            assertThat(seen).noneMatch(ServerMessage::hasStudioNeonChanged);
            assertThat(snapshot.getSnapshot().getNeonsList()).isEmpty();
        } finally {
            client.close();
            world.tell(new WorldCommand.Leave(new ParticipantId(client.selfId)));
        }
    }
}
