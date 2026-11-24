package com.jeeklee.loft.world.application.actor;

import static com.jeeklee.loft.world.application.support.WorldFixtures.FLOOR_1;
import static com.jeeklee.loft.world.application.support.WorldFixtures.FLOOR_2;
import static com.jeeklee.loft.world.application.support.WorldFixtures.STOOL_1;
import static com.jeeklee.loft.world.application.support.WorldFixtures.STOOL_2;
import static com.jeeklee.loft.world.application.support.WorldFixtures.conn;
import static com.jeeklee.loft.world.application.support.WorldFixtures.profile;
import static com.jeeklee.loft.world.application.support.WorldFixtures.user;
import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.world.application.dto.FloorBroadcast;
import com.jeeklee.loft.world.application.dto.WorldCommand;
import com.jeeklee.loft.world.application.dto.WorldSettings;
import com.jeeklee.loft.world.application.support.WorldFixtures;
import com.jeeklee.loft.world.domain.event.FloorEvent;
import com.jeeklee.loft.world.domain.event.WorldReply;
import com.jeeklee.loft.world.domain.exception.WorldErrorCode;
import com.jeeklee.loft.world.domain.model.common.Facing;
import com.jeeklee.loft.world.domain.model.common.WorldPoint;
import com.jeeklee.loft.world.domain.model.floor.FloorId;
import com.jeeklee.loft.world.domain.model.floor.FloorSummary;
import com.jeeklee.loft.world.domain.model.presence.LeaveReason;
import com.jeeklee.loft.world.domain.model.presence.Presence;
import com.jeeklee.loft.world.domain.model.studio.StudioSlot;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class WorldActorFloorsTest extends WorldActorTestBase {

    @BeforeEach
    void joinTwo() {
        join(1, "a");
        join(2, "b");
        outbox.clear();
    }

    private void elevator(int user, String connection, String floor) {
        actor.tell(new WorldCommand.UseElevator(user(user), conn(connection), new FloorId(floor)));
    }

    private void sit(int user, String connection, String seat) {
        actor.tell(new WorldCommand.Sit(user(user), conn(connection), seat));
    }

    // --- elevator

    @Test
    void theElevatorMovesThePersonToTheOtherFloorInOneStepPerFloor() {
        join(3, "up-there");
        walk(3, "up-there", 32, 224);
        elevator(3, "up-there", "2");
        outbox.clear();

        walk(1, "a", 32, 224);
        tick();
        outbox.clear();
        elevator(1, "a", "2");

        assertThat(eventsTo("b")).containsExactly(new FloorEvent.PresenceLeft(user(1), LeaveReason.FLOOR_CHANGED));
        WorldReply.FloorChanged changed = (WorldReply.FloorChanged) lastReplyTo("a");
        assertThat(changed.from()).isEqualTo(FLOOR_1);
        assertThat(changed.to()).isEqualTo(FLOOR_2);
        assertThat(changed.snapshot().floor().number()).isEqualTo(2);
        assertThat(changed.snapshot().presences()).extracting(Presence::userId).containsExactly(user(3), user(1));
        Presence arrived = presenceOf(changed.snapshot(), 1);
        assertThat(eventsTo("up-there")).containsExactly(new FloorEvent.PresenceJoined(arrived));
        FloorBroadcast joined = outbox.broadcasts().stream()
                .filter(b -> b.floor().equals(FLOOR_2))
                .findFirst()
                .orElseThrow();
        assertThat(joined.recipients()).contains(conn("a"));
        assertThat(changed.snapshot().seq()).isEqualTo(joined.seq());
        // a no longer hears floor 1
        actor.tell(new WorldCommand.SendChat(user(2), conn("b"), "bye"));
        assertThat(eventsTo("a", FloorEvent.ChatBubble.class)).isEmpty();
    }

    @Test
    void theElevatorNeedsTheFeetNearTheElevatorArea() {
        elevator(1, "a", "2");

        assertThat(lastReplyTo("a")).isEqualTo(new WorldReply.Rejected(WorldErrorCode.NOT_AT_ELEVATOR));
        assertThat(outbox.broadcasts()).isEmpty();

        walk(1, "a", 80, 170); // within one tile of the area (0, 192, 64, 64)
        elevator(1, "a", "2");
        assertThat(lastReplyTo("a")).isInstanceOf(WorldReply.FloorChanged.class);
    }

    @Test
    void theElevatorRejectsAnUnknownOrTheCurrentFloor() {
        walk(1, "a", 32, 224);
        elevator(1, "a", "9");
        assertThat(lastReplyTo("a")).isEqualTo(new WorldReply.Rejected(WorldErrorCode.UNKNOWN_FLOOR));
        elevator(1, "a", "1");
        assertThat(lastReplyTo("a")).isEqualTo(new WorldReply.Rejected(WorldErrorCode.ALREADY_ON_FLOOR));
    }

    @Test
    void theFloorListCountsPeopleAndShowsFourEmptySlotsOnFloorTwo() {
        walk(1, "a", 32, 224);
        elevator(1, "a", "2");

        actor.tell(new WorldCommand.ListFloors(conn("b")));

        WorldReply.FloorList list = (WorldReply.FloorList) lastReplyTo("b");
        assertThat(list.floors()).extracting(FloorSummary::online).containsExactly(1, 1);
        assertThat(list.floors()).extracting(f -> f.floor().number()).containsExactly(1, 2);
        assertThat(list.floors().get(0).slots()).isEmpty();
        assertThat(list.floors().get(1).slots())
                .containsExactly(StudioSlot.empty(1), StudioSlot.empty(2), StudioSlot.empty(3), StudioSlot.empty(4));
    }

    // --- sit / stand

    @Test
    void sittingOnAFreeSeatNearbyBroadcastsSitStateAndPlacesTheAvatarOnTheSeat() {
        walk(1, "a", 60, 100);
        tick();
        outbox.clear();

        sit(1, "a", "stool-2");

        assertThat(eventsTo("b")).containsExactly(new FloorEvent.SitState(user(1), "stool-2"));
        Presence seated = presenceOf(freshSnapshot(2, "b"), 1);
        assertThat(seated.seatId()).isEqualTo("stool-2");
        assertThat(seated.position()).isEqualTo(STOOL_2);
        assertThat(seated.facing()).isEqualTo(Facing.LEFT);
    }

    @Test
    void aSeatOnACollisionCellCanBeReachedAndLeft() {
        walk(1, "a", 80, 130); // 34 px from stool-1 (on a collision cell)
        sit(1, "a", "stool-1");
        assertThat(presenceOf(freshSnapshot(1, "a"), 1).position()).isEqualTo(STOOL_1);

        advance(Duration.ofMillis(500));
        move(1, "a", 80, 144);

        assertThat(presenceOf(freshSnapshot(1, "a"), 1).seatId()).isNull();
        assertThat(presenceOf(freshSnapshot(1, "a"), 1).position()).isEqualTo(new WorldPoint(80, 144));
    }

    @Test
    void aSeatTooFarUnknownOrTakenIsRejected() {
        sit(1, "a", "stool-2"); // from the spawn (48, 48): 64 px > 48 px
        assertThat(lastReplyTo("a")).isEqualTo(new WorldReply.Rejected(WorldErrorCode.SEAT_TOO_FAR));
        sit(1, "a", "throne");
        assertThat(lastReplyTo("a")).isEqualTo(new WorldReply.Rejected(WorldErrorCode.UNKNOWN_SEAT));

        walk(2, "b", 60, 100);
        sit(2, "b", "stool-2");
        walk(1, "a", 50, 90);
        sit(1, "a", "stool-2");
        assertThat(lastReplyTo("a")).isEqualTo(new WorldReply.Rejected(WorldErrorCode.SEAT_TAKEN));
        assertThat(eventsTo("a", FloorEvent.SitState.class))
                .containsExactly(new FloorEvent.SitState(user(2), "stool-2"));
    }

    @Test
    void standBroadcastsAnEmptySeatAndIsHarmlessWhenStanding() {
        walk(1, "a", 60, 100);
        sit(1, "a", "stool-2");
        outbox.clear();

        actor.tell(new WorldCommand.Stand(user(1), conn("a")));
        actor.tell(new WorldCommand.Stand(user(1), conn("a")));

        assertThat(eventsTo("b")).containsExactly(new FloorEvent.SitState(user(1), null));
        assertThat(presenceOf(freshSnapshot(2, "b"), 1).position()).isEqualTo(STOOL_2);
    }

    @Test
    void anAcceptedMoveWhileSeatedStandsUpFirst() {
        walk(1, "a", 60, 100);
        sit(1, "a", "stool-2");
        tick();
        outbox.clear();

        advance(Duration.ofMillis(500));
        move(1, "a", 70, 112);
        tick();

        List<FloorEvent> events = eventsTo("b");
        assertThat(events).hasSize(2);
        assertThat(events.get(0)).isEqualTo(new FloorEvent.SitState(user(1), null));
        assertThat(events.get(1)).isInstanceOf(FloorEvent.PositionsBatch.class);
    }

    @Test
    void aRejectedMoveWhileSeatedKeepsThePersonSeated() {
        walk(1, "a", 60, 100);
        sit(1, "a", "stool-2");
        outbox.clear();

        move(1, "a", 300, 240);

        assertThat(lastReplyTo("a")).isInstanceOf(WorldReply.PositionCorrection.class);
        assertThat(outbox.broadcasts()).isEmpty();
        assertThat(presenceOf(freshSnapshot(1, "a"), 1).seatId()).isEqualTo("stool-2");
    }

    // --- rate limits for floor-broadcasting commands (I1)

    @Test
    void sitAndStandTogetherAreLimitedToTwoPerSecond() {
        walk(1, "a", 60, 100);
        outbox.clear();

        sit(1, "a", "stool-2");
        actor.tell(new WorldCommand.Stand(user(1), conn("a")));
        sit(1, "a", "stool-2");

        assertThat(lastReplyTo("a")).isEqualTo(new WorldReply.Rejected(WorldErrorCode.RATE_LIMITED));
        assertThat(eventsTo("b", FloorEvent.SitState.class)).hasSize(2);

        advance(Duration.ofSeconds(1));
        sit(1, "a", "stool-2");
        assertThat(eventsTo("b", FloorEvent.SitState.class)).hasSize(3);
    }

    @Test
    void theElevatorIsLimitedToOneRidePerSecond() {
        // An elevator reachable from anywhere, so only the rate limit decides.
        WorldSettings d = WorldSettings.defaults();
        WorldSettings everywhere = new WorldSettings(
                d.worldId(),
                d.entryFloor(),
                d.capacity(),
                d.tickPeriod(),
                d.grace(),
                d.checkPeriod(),
                d.movement(),
                d.chatPerSecond(),
                d.emotesPerSecond(),
                d.sitsPerSecond(),
                d.elevatorRidesPerSecond(),
                d.seatReachPx(),
                10_000);
        WorldActor lift =
                new WorldActor(everywhere, WorldFixtures.maps(), outbox, connections, scheduler, clock, Runnable::run);
        lift.tell(new WorldCommand.LoadDirectory(List.of(), List.of(FLOOR_2)));
        lift.tell(new WorldCommand.Join(user(7), profile("u7"), conn("lift")));

        lift.tell(new WorldCommand.UseElevator(user(7), conn("lift"), FLOOR_2));
        assertThat(lastReplyTo("lift")).isInstanceOf(WorldReply.FloorChanged.class);
        int broadcasts = outbox.broadcasts().size();

        advance(Duration.ofMillis(900));
        lift.tell(new WorldCommand.UseElevator(user(7), conn("lift"), FLOOR_1));
        assertThat(lastReplyTo("lift")).isEqualTo(new WorldReply.Rejected(WorldErrorCode.RATE_LIMITED));
        assertThat(outbox.broadcasts()).hasSize(broadcasts);

        advance(Duration.ofMillis(100));
        lift.tell(new WorldCommand.UseElevator(user(7), conn("lift"), FLOOR_1));
        assertThat(lastReplyTo("lift")).isInstanceOf(WorldReply.FloorChanged.class);
    }

    // --- profile

    @Test
    void aProfileUpdateIsBroadcastToTheFloor() {
        actor.tell(new WorldCommand.UpdateProfile(user(1), profile("luna")));

        assertThat(eventsTo("b")).containsExactly(new FloorEvent.PresenceUpdated(user(1), profile("luna")));
        assertThat(eventsTo("a")).containsExactly(new FloorEvent.PresenceUpdated(user(1), profile("luna")));
        assertThat(presenceOf(freshSnapshot(2, "b"), 1).profile()).isEqualTo(profile("luna"));
    }

    @Test
    void aProfileUpdateForSomeoneAbsentOrUnchangedIsIgnored() {
        actor.tell(new WorldCommand.UpdateProfile(user(9), profile("ghost")));
        actor.tell(new WorldCommand.UpdateProfile(user(1), profile("u1")));

        assertThat(outbox.broadcasts()).isEmpty();
    }
}
