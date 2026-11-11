package com.jeeklee.loft.api.realtime;

import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.protocol.v1.ServerMessage;
import com.jeeklee.loft.support.IntegrationTest;
import com.jeeklee.loft.support.LoftHttp;
import com.jeeklee.loft.world.application.command.WorldCommand;
import com.jeeklee.loft.world.application.port.StudioDirectory;
import com.jeeklee.loft.world.domain.model.ParticipantId;
import com.jeeklee.loft.world.domain.model.StudioEntry;
import com.jeeklee.loft.world.domain.model.StudioInfo;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

@IntegrationTest
@ActiveProfiles("e2e")
@TestPropertySource(
        properties = {"loft.identity.admin-bootstrap.email=owner@example.com", "loft.features.studio-designs=false"})
class StudioDesignRealtimeDisabledIT {
    @LocalServerPort
    int port;

    @Autowired
    WorldRuntime world;

    @Autowired
    StudioDirectory directory;

    @Autowired
    com.jeeklee.loft.world.application.port.FloorMaps floorMaps;

    @Test
    void nondefault_directory_entries_still_open_default_and_never_send_redesigned() throws Exception {
        var loaded = directory.load();
        world.tell(new WorldCommand.LoadDirectory(loaded.studios(), loaded.floors()));
        var original = directory.find("public-1").orElseThrow();
        world.tell(new WorldCommand.StudioChanged(design(original, "live")));
        var http = new LoftHttp(port);
        String cookie = http.devLogin("owner@example.com", "사장님");
        try (var socket = new SocketCleanup(StudioTestClient.connect(port, cookie))) {
            var client = socket.client;
            client.join();
            var hall = floorMaps.load().hall();
            var door = hall.door("public-studio:1").orElseThrow().area();
            StudioDesignRealtimeIT.walkNear(
                    client,
                    hall,
                    new com.jeeklee.loft.world.domain.model.WorldPoint(
                            door.x() + door.width() / 2, door.y() + door.height() / 2));
            assertThat(client.entered("public-1", "")
                            .getStudioEntered()
                            .getSnapshot()
                            .getFloor()
                            .getMapId())
                    .isEqualTo("studio");
            client.drain();
            world.tell(new WorldCommand.StudioChanged(design(original, "vinyl")));
            var frames = client.until(ServerMessage::hasStudioUpdated);
            assertThat(frames).noneMatch(ServerMessage::hasStudioRedesigned);
            assertThat(http.send(
                                    "PUT",
                                    "/api/admin/studios/public-1/design",
                                    cookie,
                                    "{\"design\":\"recording\"}",
                                    true)
                            .statusCode())
                    .isEqualTo(404);
            client.assertNothing(ServerMessage::hasStudioRedesigned, 300);
        }
    }

    static StudioEntry design(StudioEntry entry, String design) {
        StudioInfo i = entry.info();
        return new StudioEntry(
                new StudioInfo(
                        i.studioId(),
                        i.name(),
                        i.owner(),
                        i.locked(),
                        i.floor(),
                        i.slot(),
                        i.kind(),
                        i.plateColor(),
                        i.intro(),
                        i.photoVersion(),
                        design),
                entry.lockVersion());
    }

    final class SocketCleanup implements AutoCloseable {
        final StudioTestClient client;

        SocketCleanup(StudioTestClient client) {
            this.client = client;
        }

        @Override
        public void close() throws Exception {
            client.close();
            world.tell(new WorldCommand.Leave(new ParticipantId(client.selfId)));
        }
    }
}
