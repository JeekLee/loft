package com.jeeklee.loft.world.application.actor;

import static com.jeeklee.loft.world.application.support.WorldFixtures.FLOOR_1;
import static com.jeeklee.loft.world.application.support.WorldFixtures.FLOOR_2;
import static com.jeeklee.loft.world.application.support.WorldFixtures.conn;
import static com.jeeklee.loft.world.application.support.WorldFixtures.profile;
import static com.jeeklee.loft.world.application.support.WorldFixtures.publicStudio;
import static com.jeeklee.loft.world.application.support.WorldFixtures.user;
import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.world.application.command.EntryGrant;
import com.jeeklee.loft.world.application.command.WorldCommand;
import com.jeeklee.loft.world.application.port.AudibleSet;
import com.jeeklee.loft.world.application.port.AudienceSpace;
import com.jeeklee.loft.world.application.port.FloorBroadcast;
import com.jeeklee.loft.world.application.port.RoomId;
import com.jeeklee.loft.world.application.port.WorldOutbox;
import com.jeeklee.loft.world.application.support.WorldFixtures;
import com.jeeklee.loft.world.domain.event.WorldReply;
import com.jeeklee.loft.world.domain.model.presence.ConnectionId;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * M5 P6: the audience copy (who is in which studio room or in the hall) and the occupancy feed playback reads; the
 * copy is published before the command's replies reach the outbox (plan "모델 결정", Ruling R3).
 */
class WorldActorAudienceTest extends WorldActorTestBase {

    private static final AudienceSpace HALL = AudienceSpace.HALL;
    private static final AudienceSpace PUBLIC_2 = new AudienceSpace.Room(new RoomId("public-2"));

    private final List<String> occupancy = new ArrayList<>();

    @BeforeEach
    void listen() {
        actor.occupancy().subscribe((space, occupied) -> occupancy.add(name(space) + (occupied ? "+" : "-")));
        actor.tell(new WorldCommand.LoadDirectory(List.of(publicStudio(2)), List.of(FLOOR_2)));
    }

    @Test
    void joining_puts_someone_in_the_hall_and_entering_a_studio_moves_them_to_its_room() {
        join(1, "a");
        join(2, "b");

        assertThat(actor.audience().spaceOf(user(1))).contains(HALL);
        assertThat(actor.audience().hallFloor()).isEqualTo(FLOOR_1);
        assertThat(actor.audience().members(HALL)).containsExactlyInAnyOrder(user(1), user(2));
        assertThat(actor.audience().connections(HALL)).containsExactlyInAnyOrder(conn("a"), conn("b"));
        assertThat(occupancy).containsExactly("hall+");

        enter(1, "a");

        assertThat(actor.audience().spaceOf(user(1))).contains(PUBLIC_2);
        assertThat(actor.audience().members(PUBLIC_2)).containsExactly(user(1));
        assertThat(actor.audience().connections(PUBLIC_2)).containsExactly(conn("a"));
        assertThat(actor.audience().members(HALL)).containsExactly(user(2));
        assertThat(occupancy).containsExactly("hall+", "public-2+");

        actor.tell(new WorldCommand.LeaveStudio(user(1), conn("a")));
        assertThat(actor.audience().spaceOf(user(1))).contains(HALL);
        assertThat(actor.audience().members(PUBLIC_2)).isEmpty();
        assertThat(occupancy).containsExactly("hall+", "public-2+", "public-2-");
    }

    @Test
    void the_last_one_out_of_the_hall_empties_it_and_floor_two_is_no_space() {
        join(1, "a");
        walk(1, "a", 48, 176);
        advance(Duration.ofSeconds(1));

        actor.tell(new WorldCommand.UseElevator(user(1), conn("a"), FLOOR_2));

        assertThat(lastReplyTo("a")).isInstanceOf(WorldReply.FloorChanged.class);
        assertThat(actor.audience().spaceOf(user(1))).isEmpty();
        assertThat(actor.audience().members(HALL)).isEmpty();
        assertThat(occupancy).containsExactly("hall+", "hall-");
    }

    @Test
    void the_grace_keeps_someone_in_the_audience_without_a_connection_and_a_reconnect_brings_the_new_one() {
        join(1, "a");
        enter(1, "a");
        actor.tell(new WorldCommand.SetAway(user(1), conn("a"), true));
        assertThat(actor.audience().members(PUBLIC_2)).containsExactly(user(1));
        assertThat(actor.audience().connections(PUBLIC_2)).containsExactly(conn("a"));
        assertThat(presenceOf(freshSnapshot(1, "a"), 1).away()).isTrue();
        actor.tell(new WorldCommand.Disconnect(user(1), conn("a")));
        advance(Duration.ofMinutes(9));

        assertThat(actor.audience().members(PUBLIC_2)).containsExactly(user(1));
        assertThat(actor.audience().connections(PUBLIC_2)).isEmpty();

        actor.tell(new WorldCommand.Join(user(1), profile("u1"), conn("a2")));

        assertThat(actor.audience().connections(PUBLIC_2)).containsExactly(conn("a2"));
        // One command emptied the hall and filled the room: the emptied space is told first.
        assertThat(occupancy).containsExactly("hall+", "hall-", "public-2+");
    }

    @Test
    void leaving_the_world_from_a_room_empties_it() {
        join(1, "a");
        enter(1, "a");

        actor.tell(new WorldCommand.Leave(user(1)));

        assertThat(actor.audience().spaceOf(user(1))).isEmpty();
        assertThat(actor.audience().members(PUBLIC_2)).isEmpty();
        assertThat(occupancy).containsExactly("hall+", "hall-", "public-2+", "public-2-");
    }

    @Test
    void the_copy_is_published_before_the_baseline_reaches_the_outbox() {
        List<String> seenAtReply = new ArrayList<>();
        WorldActor[] probed = new WorldActor[1];
        WorldOutbox probe = new WorldOutbox() {
            @Override
            public void reply(ConnectionId to, WorldReply reply) {
                if (reply instanceof WorldReply.Snapshot
                        || reply instanceof WorldReply.StudioEntered
                        || reply instanceof WorldReply.StudioExited) {
                    Optional<AudienceSpace> space = probed[0].audience().spaceOf(user(1));
                    seenAtReply.add(reply.getClass().getSimpleName() + ":"
                            + space.map(WorldActorAudienceTest::name).orElse("-"));
                }
            }

            @Override
            public void broadcast(FloorBroadcast broadcast) {}

            @Override
            public void performState(com.jeeklee.loft.world.application.port.PerformState state) {}

            @Override
            public void stageChanged(com.jeeklee.loft.world.application.port.StageChange change) {}

            @Override
            public void audibleSet(AudibleSet update) {}
        };
        probed[0] = new WorldActor(settings, WorldFixtures.maps(), probe, connections, scheduler, clock, Runnable::run);
        probed[0].tell(new WorldCommand.LoadDirectory(List.of(publicStudio(2)), List.of(FLOOR_2)));

        probed[0].tell(new WorldCommand.Join(user(1), profile("u1"), conn("a")));
        probed[0].tell(new WorldCommand.EnterStudio(user(1), conn("a"), "public-2", EntryGrant.NONE));
        probed[0].tell(new WorldCommand.LeaveStudio(user(1), conn("a")));

        assertThat(seenAtReply).containsExactly("Snapshot:hall", "StudioEntered:public-2", "StudioExited:hall");
    }

    private void enter(int user, String connection) {
        actor.tell(new WorldCommand.EnterStudio(user(user), conn(connection), "public-2", EntryGrant.NONE));
        assertThat(lastReplyTo(connection)).isInstanceOf(WorldReply.StudioEntered.class);
    }

    private static String name(AudienceSpace space) {
        return switch (space) {
            case AudienceSpace.Hall hall -> "hall";
            case AudienceSpace.Room room -> room.room().studioId();
        };
    }
}
