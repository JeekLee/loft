package com.jeeklee.loft.api.realtime;

import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.protocol.v1.*;
import com.jeeklee.loft.studio.application.service.StudioAllocationService;
import com.jeeklee.loft.studio.application.service.StudioApplicationService;
import com.jeeklee.loft.studio.domain.model.MemberId;
import com.jeeklee.loft.studio.domain.model.StudioId;
import com.jeeklee.loft.support.IntegrationTest;
import com.jeeklee.loft.support.LoftHttp;
import com.jeeklee.loft.world.application.command.WorldCommand;
import com.jeeklee.loft.world.application.port.StudioDirectory;
import com.jeeklee.loft.world.domain.model.ParticipantId;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

@IntegrationTest
@ActiveProfiles("e2e")
// Own navigation remains available with notifications and friends disabled.
@TestPropertySource(properties = {"loft.features.friends=false", "loft.features.notifications=false"})
class OwnStudioRealtimeIT {
    private static final MemberId ADMIN = new MemberId(UUID.randomUUID().toString());

    @LocalServerPort
    int port;

    @Autowired
    WorldRuntime world;

    @Autowired
    StudioDirectory directory;

    @Autowired
    StudioApplicationService applications;

    @Autowired
    StudioAllocationService allocation;

    @Autowired
    com.jeeklee.loft.world.application.port.FloorMaps floorMaps;

    private final List<StudioTestClient> clients = new ArrayList<>();

    @AfterEach
    void leave() throws Exception {
        for (var client : clients) {
            client.close();
            world.tell(new WorldCommand.Leave(new ParticipantId(client.selfId)));
        }
    }

    @Test
    void hallOwnerEntersLockedOwnStudioAndSameRoomRequestDoesNotReenter() throws Exception {
        var owner = user();
        String studio = approve(owner);
        allocation.lock(new MemberId(owner.selfId), "owner-secret");
        reload();
        var reply = visit(owner);
        assertThat(reply.getStudioEntered().getStudio().getStudioId()).isEqualTo(studio);
        assertThat(reply.getStudioEntered().getStudio().getLocked()).isTrue();
        long seq = reply.getStudioEntered().getSnapshot().getSeq();
        var again = visit(owner);
        // An idempotent reply, matching friend visits: no second presence event or room transition.
        assertThat(again.getStudioEntered().getSnapshot().getSeq()).isEqualTo(seq);
        owner.assertNothing(ServerMessage::hasStudioEntered, 150);
    }

    @Test
    void ownerOnAnotherFloorTeleportsDirectlyInside() throws Exception {
        var owner = user();
        String studio = approve(owner);
        while (directory.load().floors().size() < 2) approve(user());
        String ownFloor = directory.find(studio).orElseThrow().info().floor().value();
        String otherFloor = directory.load().floors().stream()
                .map(floor -> floor.value())
                .filter(floor -> !floor.equals(ownFloor))
                .findFirst()
                .orElseThrow();
        owner.rideTo(otherFloor);
        assertThat(visit(owner).getStudioEntered().getStudio().getStudioId()).isEqualTo(studio);
    }

    @Test
    void ownerInsideAnotherStudioTeleportsDirectlyInside() throws Exception {
        var owner = user();
        String studio = approve(owner);
        var hall = floorMaps.load().hall();
        var door = hall.door("public-studio:1").orElseThrow().area();
        StudioDesignRealtimeIT.walkNear(
                owner,
                hall,
                new com.jeeklee.loft.world.domain.model.WorldPoint(
                        door.x() + door.width() / 2, door.y() + door.height() / 2));
        owner.entered("public-1", "");
        assertThat(visit(owner).getStudioEntered().getStudio().getStudioId()).isEqualTo(studio);
    }

    @Test
    void noAllocationCannotTargetSomebodyElsesStudio() throws Exception {
        var owner = user();
        approve(owner);
        var stranger = user();
        assertThat(visit(stranger).getError().getCode()).isEqualTo("STU-005");
    }

    @Test
    void revokedAllocationIsRejected() throws Exception {
        var owner = user();
        String studio = approve(owner);
        allocation.revoke(new StudioId(studio), ADMIN, "회수");
        assertThat(visit(owner).getError().getCode()).isEqualTo("STU-005");
    }

    @Test
    void returnedAllocationIsRejected() throws Exception {
        var owner = user();
        approve(owner);
        allocation.returnStudio(new MemberId(owner.selfId));
        assertThat(visit(owner).getError().getCode()).isEqualTo("STU-005");
    }

    private StudioTestClient user() throws Exception {
        String name = "own" + UUID.randomUUID().toString().substring(0, 8);
        String cookie = new LoftHttp(port).devLogin(name + "@example.com", name);
        var client = StudioTestClient.connect(port, cookie);
        client.cookie = cookie;
        client.join();
        clients.add(client);
        return client;
    }

    private String approve(StudioTestClient user) {
        var result = allocation.approve(applications.submit(new MemberId(user.selfId), "내 작업실", ""), ADMIN);
        reload();
        return result.studioId().value();
    }

    private void reload() {
        var loaded = directory.load();
        world.tell(new WorldCommand.LoadDirectory(loaded.studios(), loaded.floors()));
    }

    private static ServerMessage visit(StudioTestClient user) throws Exception {
        user.send(ClientMessage.newBuilder()
                .setVisitOwnStudio(VisitOwnStudio.getDefaultInstance())
                .build());
        return user.next(message -> message.hasStudioEntered() || message.hasError());
    }
}
