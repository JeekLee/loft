package com.jeeklee.loft.api.realtime;

import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.protocol.v1.ClientMessage;
import com.jeeklee.loft.protocol.v1.ServerMessage;
import com.jeeklee.loft.protocol.v1.Sit;
import com.jeeklee.loft.studio.application.service.StudioAllocationService;
import com.jeeklee.loft.studio.application.service.StudioApplicationService;
import com.jeeklee.loft.studio.domain.model.common.MemberId;
import com.jeeklee.loft.support.IntegrationTest;
import com.jeeklee.loft.support.LoftHttp;
import com.jeeklee.loft.world.application.dto.WorldCommand;
import com.jeeklee.loft.world.application.port.FloorMaps;
import com.jeeklee.loft.world.application.port.StudioDirectory;
import com.jeeklee.loft.world.domain.model.common.ParticipantId;
import com.jeeklee.loft.world.domain.model.common.WorldPoint;
import com.jeeklee.loft.world.domain.model.floor.Cell;
import com.jeeklee.loft.world.domain.model.floor.FloorMap;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

@IntegrationTest
@ActiveProfiles("e2e")
@TestPropertySource(properties = "loft.identity.admin-bootstrap.email=owner@example.com")
class StudioDesignRealtimeIT {
    @LocalServerPort
    int port;

    @Autowired
    com.jeeklee.loft.world.application.port.WorldExecution world;

    @Autowired
    StudioDirectory directory;

    @Autowired
    StudioApplicationService applications;

    @Autowired
    StudioAllocationService allocation;

    @Autowired
    FloorMaps floorMaps;

    final List<StudioTestClient> clients = new ArrayList<>();

    @BeforeEach
    void load() {
        var loaded = directory.load();
        world.tell(new WorldCommand.LoadDirectory(loaded.studios(), loaded.floors()));
    }

    @AfterEach
    void leave() throws Exception {
        for (var client : clients) {
            client.close();
            world.tell(new WorldCommand.Leave(new ParticipantId(client.selfId)));
        }
    }

    StudioTestClient onFloorTwo(String email, String name) throws Exception {
        String cookie = new LoftHttp(port).devLogin(email, name);
        var client = StudioTestClient.connect(port, cookie);
        client.cookie = cookie;
        clients.add(client);
        client.join();
        client.rideTo("2");
        return client;
    }

    @Test
    void owner_put_relayouts_both_sockets_in_place_without_voice_or_playback_reentry() throws Exception {
        var owner = onFloorTwo("design-owner@example.com", "디자인주인");
        var guest = onFloorTwo("design-guest@example.com", "디자인손님");
        String id = allocation
                .approve(
                        applications.submit(new MemberId(owner.selfId), "디자인방", ""),
                        new MemberId(UUID.randomUUID().toString()))
                .studioId()
                .value();
        owner.walkToDoor(1);
        owner.entered(id, "");
        owner.next(ServerMessage::hasPlaybackState);
        guest.walkToDoor(1);
        guest.entered(id, "");
        boolean playbackSeen = false;
        boolean hearingSeen = false;
        while (!playbackSeen || !hearingSeen) {
            var m = guest.next(frame -> frame.hasPlaybackState() || frame.hasVoiceAudibleSet());
            playbackSeen |= m.hasPlaybackState();
            hearingSeen |= m.hasVoiceAudibleSet()
                    && m.getVoiceAudibleSet().getAudibleParticipantIdsList().contains(owner.selfId);
        }
        owner.next(m -> m.hasVoiceAudibleSet()
                && m.getVoiceAudibleSet().getAudibleParticipantIdsList().contains(guest.selfId));
        FloorMap old = floorMaps.load().studio();
        var seat = old.seats().getFirst();
        walkNear(owner, old, seat.point());
        owner.send(ClientMessage.newBuilder()
                .setSit(Sit.newBuilder().setSeatId(seat.id()))
                .build());
        owner.next(m -> m.hasSitState() && m.getSitState().getUserId().equals(owner.selfId));
        owner.requestPlayback();
        var playback = owner.next(ServerMessage::hasPlaybackState).getPlaybackState();
        owner.drain();
        guest.drain();

        var response = new LoftHttp(port)
                .send("PUT", "/api/me/studio/design", owner.cookie, "{\"design\":\"listening\"}", true);
        assertThat(response.statusCode()).isEqualTo(200);
        var spawn = floorMaps.load().studio("listening").spawns().getFirst();
        for (var client : clients) {
            List<ServerMessage> frames = client.until(ServerMessage::hasStudioUpdated);
            assertThat(frames)
                    .filteredOn(ServerMessage::hasStudioRedesigned)
                    .singleElement()
                    .satisfies(m -> {
                        assertThat(m.getSeq()).isZero();
                        assertThat(m.getScope().getStudioId()).isEqualTo(id);
                        assertThat(m.getScope().getFloorId()).isEmpty();
                        var snapshot = m.getStudioRedesigned().getSnapshot();
                        assertThat(snapshot.getFloor().getMapId()).isEqualTo("studio-listening");
                        assertThat(snapshot.getStudio().getDesign()).isEqualTo("listening");
                        assertThat(snapshot.getPresencesList()).hasSize(2).allSatisfy(p -> {
                            assertThat(p.getX()).isEqualTo(spawn.x());
                            assertThat(p.getY()).isEqualTo(spawn.y());
                            assertThat(p.getSeatId()).isEmpty();
                            assertThat(p.getMoving()).isFalse();
                        });
                    });
            assertThat(frames)
                    .noneMatch(ServerMessage::hasStudioEntered)
                    .noneMatch(ServerMessage::hasStudioExited)
                    .noneMatch(ServerMessage::hasPlaybackState)
                    .noneMatch(ServerMessage::hasVoiceAudibleSet);
            client.assertNothing(
                    m -> m.hasStudioEntered() || m.hasStudioExited() || m.hasPlaybackState() || m.hasVoiceAudibleSet(),
                    300);
        }
        owner.requestPlayback();
        assertThat(owner.next(ServerMessage::hasPlaybackState).getPlaybackState())
                .isEqualTo(playback);
    }

    /** Follow loaded walk-model cells to seat reach; generated maps may move props in later art revisions. */
    static void walkNear(StudioTestClient client, FloorMap map, WorldPoint target) throws Exception {
        Cell start = map.cellOf(new WorldPoint(client.x, client.y));
        ArrayDeque<Cell> queue = new ArrayDeque<>();
        Map<Cell, Cell> parents = new HashMap<>();
        queue.add(start);
        parents.put(start, start);
        Cell goal = null;
        while (!queue.isEmpty()) {
            Cell cell = queue.remove();
            if (map.centreOf(cell).distanceTo(target) <= 48) {
                goal = cell;
                break;
            }
            for (Cell next : List.of(
                    new Cell(cell.column() + 1, cell.row()),
                    new Cell(cell.column() - 1, cell.row()),
                    new Cell(cell.column(), cell.row() + 1),
                    new Cell(cell.column(), cell.row() - 1))) {
                if (!parents.containsKey(next)
                        && !map.isBlocked(next)
                        && !map.inBooth(map.centreOf(next))
                        && !map.isStepBlocked(cell, next)) {
                    parents.put(next, cell);
                    queue.add(next);
                }
            }
        }
        assertThat(goal).as("reachable seat approach").isNotNull();
        List<Cell> path = new ArrayList<>();
        for (Cell at = java.util.Objects.requireNonNull(goal);
                !at.equals(start);
                at = java.util.Objects.requireNonNull(parents.get(at))) path.addFirst(at);
        for (Cell cell : path) {
            var point = map.centreOf(cell);
            client.walkTo(point.x(), point.y());
        }
    }
}
