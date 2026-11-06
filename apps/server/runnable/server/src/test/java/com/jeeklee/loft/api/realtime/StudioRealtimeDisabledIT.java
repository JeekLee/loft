package com.jeeklee.loft.api.realtime;

import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.protocol.v1.FloorSummary;
import com.jeeklee.loft.protocol.v1.ServerMessage;
import com.jeeklee.loft.protocol.v1.Snapshot;
import com.jeeklee.loft.protocol.v1.StudioSlot;
import com.jeeklee.loft.protocol.v1.StudioSlotState;
import com.jeeklee.loft.studio.application.service.AllocatedStudio;
import com.jeeklee.loft.studio.application.service.StudioAllocationService;
import com.jeeklee.loft.studio.application.service.StudioApplicationService;
import com.jeeklee.loft.studio.domain.model.MemberId;
import com.jeeklee.loft.support.IntegrationTest;
import com.jeeklee.loft.support.LoftHttp;
import com.jeeklee.loft.world.application.command.WorldCommand;
import com.jeeklee.loft.world.application.port.StudioDirectory;
import com.jeeklee.loft.world.domain.model.ParticipantId;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.assertj.core.groups.Tuple;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

/**
 * M4 S5 with {@code loft.features.studios} off, as in production until M4 ships (rule 11, Ruling R18): floors still
 * come from the studio directory, so floor 2 (seeded by the migration) is exactly the M2 floor, but no studio, notice
 * or FloorsChanged hint reaches a client and studio entry is refused as unknown input (COM-400). Same context
 * configuration as the studio API's flag-off IT (KI-008).
 */
@IntegrationTest
@ActiveProfiles("e2e")
@TestPropertySource(
        properties = {"loft.identity.admin-bootstrap.email=owner@example.com", "loft.features.studios=false"})
class StudioRealtimeDisabledIT {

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

    private final List<StudioTestClient> clients = new ArrayList<>();

    /** What StudioWorldFeed tells at start with the flag off: the floors, no studios. */
    @BeforeEach
    void worldFollowsTheCleanDirectory() {
        world.tell(new WorldCommand.LoadDirectory(List.of(), directory.load().floors()));
    }

    @AfterEach
    void leave() throws Exception {
        for (StudioTestClient client : clients) {
            client.close();
            if (client.selfId != null) {
                world.tell(new WorldCommand.Leave(new ParticipantId(client.selfId)));
            }
        }
    }

    @Test
    void floorTwoIsTheSeededFloorWithTheTemplateMapAndFourEmptyDoors() throws Exception {
        StudioTestClient luna = joined("luna@example.com", "루나");

        Snapshot floor = luna.rideTo("2").getFloorChanged().getSnapshot();

        assertFloorTwoAsBefore(floor);
    }

    @Test
    void studioEntryIsRefusedAsUnknownInput() throws Exception {
        StudioTestClient luna = joined("luna@example.com", "루나");
        luna.rideTo("2");
        luna.walkToDoor(1);

        luna.enter("public-1", "");
        ServerMessage enter = luna.next(ServerMessage::hasError);
        luna.leave();
        ServerMessage leave = luna.next(ServerMessage::hasError);

        assertThat(enter.getError().getCode()).isEqualTo("COM-400");
        assertThat(leave.getError().getCode()).isEqualTo("COM-400");
    }

    @Test
    void approvalsStayInvisibleButNewFloorsStillAppear() throws Exception {
        StudioTestClient luna = joined("luna@example.com", "루나");
        luna.rideTo("2");
        luna.drain();

        allocation.approve(applications.submit(new MemberId(luna.selfId), "루나의 방", ""), ADMIN);
        AllocatedStudio fifth = null;
        for (int i = 2; i <= 5; i++) {
            fifth = allocation.approve(
                    applications.submit(new MemberId(UUID.randomUUID().toString()), "작업실 " + i, ""), ADMIN);
        }
        assertThat(fifth).isNotNull();
        assertThat(fifth.location().floor().value()).isEqualTo(3);

        luna.assertNothing(
                m -> m.hasStudioNotice() || m.hasStudioSlotUpdated() || m.hasFloorsChanged() || m.hasStudioExited(),
                2500);
        luna.listFloors();
        var list = luna.next(ServerMessage::hasFloorList).getFloorList();
        assertThat(list.getPublicStudiosList()).isEmpty();
        List<FloorSummary> floors = list.getFloorsList();
        assertThat(floors).extracting(FloorSummary::getFloorId).contains("1", "2", "3");
        assertThat(floors.stream().flatMap(f -> f.getSlotsList().stream()))
                .allMatch(slot -> slot.getState() == StudioSlotState.STUDIO_SLOT_STATE_EMPTY);
    }

    /** Floor 2 after V6: id "2", number 2, the floor template, four EMPTY doors 1–4 (M2's test floor, R2). */
    static void assertFloorTwoAsBefore(Snapshot floor) {
        assertThat(floor.getFloor().getFloorId()).isEqualTo("2");
        assertThat(floor.getFloor().getNumber()).isEqualTo(2);
        assertThat(floor.getFloor().getMapId()).isEqualTo("floor-template");
        assertThat(floor.getSlotsList())
                .extracting(StudioSlot::getSlot, StudioSlot::getState, StudioSlot::getStudioId)
                .containsExactly(
                        Tuple.tuple(1, StudioSlotState.STUDIO_SLOT_STATE_EMPTY, ""),
                        Tuple.tuple(2, StudioSlotState.STUDIO_SLOT_STATE_EMPTY, ""),
                        Tuple.tuple(3, StudioSlotState.STUDIO_SLOT_STATE_EMPTY, ""),
                        Tuple.tuple(4, StudioSlotState.STUDIO_SLOT_STATE_EMPTY, ""));
    }

    private StudioTestClient joined(String email, String name) throws Exception {
        StudioTestClient client = StudioTestClient.connect(port, new LoftHttp(port).devLogin(email, name));
        clients.add(client);
        client.join();
        return client;
    }
}
