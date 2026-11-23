package com.jeeklee.loft.world.application.actor;

import static com.jeeklee.loft.world.application.support.WorldFixtures.SPAWN_A;
import static com.jeeklee.loft.world.application.support.WorldFixtures.STOOL_2;
import static com.jeeklee.loft.world.application.support.WorldFixtures.conn;
import static com.jeeklee.loft.world.application.support.WorldFixtures.profile;
import static com.jeeklee.loft.world.application.support.WorldFixtures.user;
import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.world.application.command.WorldCommand;
import com.jeeklee.loft.world.domain.event.FloorEvent;
import com.jeeklee.loft.world.domain.event.WorldReply;
import com.jeeklee.loft.world.domain.model.common.Facing;
import com.jeeklee.loft.world.domain.model.common.WorldPoint;
import com.jeeklee.loft.world.domain.model.floor.FloorSnapshot;
import com.jeeklee.loft.world.domain.model.presence.LeaveReason;
import com.jeeklee.loft.world.domain.model.presence.PositionUpdate;
import com.jeeklee.loft.world.domain.model.presence.Presence;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class WorldActorGraceTest extends WorldActorTestBase {

    @BeforeEach
    void joinTwo() {
        join(1, "a");
        join(2, "b");
        walk(2, "b", 60, 100);
        actor.tell(new WorldCommand.Sit(user(2), conn("b"), "stool-2"));
        tick();
        outbox.clear();
    }

    @Test
    void intentionalExitKeepsSeatAndCapacityUntilLeaveGraceWithoutAway() {
        for (int i = 3; i <= settings.capacity(); i++) join(i, "c" + i);
        outbox.clear();
        actor.tell(new WorldCommand.Disconnect(user(2), conn("b"), true));
        assertThat(eventsTo("a", FloorEvent.PresenceLeft.class)).isEmpty();
        advance(Duration.ofSeconds(9));
        assertThat(presenceOf(freshSnapshot(1, "a"), 2).seatId()).isEqualTo("stool-2");
        assertThat(eventsTo("a", FloorEvent.PresenceUpdated.class)).isEmpty();
        actor.tell(new WorldCommand.Disconnect(user(2), conn("b"), true)); // duplicate close cannot extend the grace
        advance(Duration.ofSeconds(2));
        assertThat(eventsTo("a", FloorEvent.PresenceLeft.class))
                .containsExactly(new FloorEvent.PresenceLeft(user(2), LeaveReason.DISCONNECTED));
        assertThat(eventsTo("a", FloorEvent.PresenceUpdated.class)).isEmpty();
        join(settings.capacity() + 1, "new");
        assertThat(lastReplyTo("new")).isInstanceOf(WorldReply.Snapshot.class);
        walk(1, "a", 60, 100);
        actor.tell(new WorldCommand.Sit(user(1), conn("a"), "stool-2"));
        assertThat(presenceOf(freshSnapshot(1, "a"), 1).seatId()).isEqualTo("stool-2");
        advance(Duration.ofMinutes(1));
        assertThat(eventsTo("a", FloorEvent.PresenceLeft.class)).hasSize(1);
    }

    @Test
    void intentionalExitResumesTheSameSeatSilentlyWithinTenSeconds() {
        actor.tell(new WorldCommand.Disconnect(user(2), conn("b"), true));
        advance(Duration.ofSeconds(9));
        join(2, "b2");
        Presence resumed = presenceOf(snapshotOf("b2"), 2);
        assertThat(resumed.position()).isEqualTo(STOOL_2);
        assertThat(resumed.seatId()).isEqualTo("stool-2");
        assertThat(resumed.away()).isFalse();
        advance(Duration.ofSeconds(12));
        assertThat(eventsTo("a", FloorEvent.PresenceUpdated.class)).isEmpty();
        assertThat(eventsTo("a", FloorEvent.PresenceJoined.class)).isEmpty();
        assertThat(eventsTo("a", FloorEvent.PresenceLeft.class)).isEmpty();
    }

    @Test
    void intentionalExitOfAReplacedConnectionDoesNotRemoveCurrentPresence() {
        join(2, "new-b");
        outbox.clear();
        actor.tell(new WorldCommand.Disconnect(user(2), conn("b"), true));
        assertThat(presenceOf(freshSnapshot(1, "a"), 2)).isNotNull();
        assertThat(eventsTo("a", FloorEvent.PresenceLeft.class)).isEmpty();
    }

    @Test
    void intentionalExitUsesLeaveGraceWhenThePeriodicCheckDetectedTheClosedSocketFirst() {
        connections.close(conn("b"));
        advance(Duration.ofSeconds(2));
        assertThat(presenceOf(freshSnapshot(1, "a"), 2).away()).isTrue();
        outbox.clear();
        actor.tell(new WorldCommand.Disconnect(user(2), conn("b"), true));
        assertThat(eventsTo("a", FloorEvent.PresenceLeft.class)).isEmpty();
        advance(Duration.ofSeconds(11));
        assertThat(eventsTo("a", FloorEvent.PresenceLeft.class))
                .containsExactly(new FloorEvent.PresenceLeft(user(2), LeaveReason.DISCONNECTED));
    }

    @Test
    void oldIntentionalExitCannotRemoveAReplacementWhoseSocketAlsoDropped() {
        join(2, "new-b");
        connections.close(conn("new-b"));
        advance(Duration.ofSeconds(2));
        outbox.clear();
        actor.tell(new WorldCommand.Disconnect(user(2), conn("b"), true));
        assertThat(presenceOf(freshSnapshot(1, "a"), 2).away()).isTrue();
        assertThat(eventsTo("a", FloorEvent.PresenceLeft.class)).isEmpty();
    }

    @Test
    void theDefaultGraceIsTenMinutes() {
        assertThat(settings.grace()).isEqualTo(Duration.ofMinutes(10));
        assertThat(settings.leaveGrace()).isEqualTo(Duration.ofSeconds(10));
    }

    @Test
    void aReconnectWithinTheGraceResumesTheSamePresenceSilently() {
        actor.tell(new WorldCommand.Disconnect(user(2), conn("b")));
        advance(Duration.ofMinutes(9));
        Presence away = presenceOf(freshSnapshot(1, "a"), 2);
        assertThat(away.away()).isTrue();
        assertThat(away.seatId()).isEqualTo("stool-2");
        assertThat(away.position()).isEqualTo(STOOL_2);

        join(2, "b2");

        Presence resumed = presenceOf(snapshotOf("b2"), 2);
        assertThat(resumed.position()).isEqualTo(STOOL_2);
        assertThat(resumed.seatId()).isEqualTo("stool-2");
        assertThat(resumed.away()).isFalse();
        assertThat(eventsTo("a", FloorEvent.PresenceUpdated.class)).hasSize(2);
        assertThat(eventsTo("a", FloorEvent.PresenceJoined.class)).isEmpty();
        advance(Duration.ofMinutes(5));
        assertThat(eventsTo("a", FloorEvent.PresenceLeft.class)).isEmpty();
    }

    @Test
    void aDisconnectedPresenceStaysVisibleButReceivesNothing() {
        actor.tell(new WorldCommand.Disconnect(user(2), conn("b")));
        actor.tell(new WorldCommand.SendChat(user(1), conn("a"), "anyone?"));

        assertThat(presenceOf(freshSnapshot(1, "a"), 2).seatId()).isEqualTo("stool-2");
        assertThat(eventsTo("b")).isEmpty();
    }

    @Test
    void afterTheGraceThePresenceLeavesAsDisconnected() {
        actor.tell(new WorldCommand.Disconnect(user(2), conn("b")));
        advance(Duration.ofMinutes(9));
        assertThat(eventsTo("a", FloorEvent.PresenceLeft.class)).isEmpty();

        advance(Duration.ofMinutes(2));

        assertThat(eventsTo("a", FloorEvent.PresenceLeft.class))
                .containsExactly(new FloorEvent.PresenceLeft(user(2), LeaveReason.DISCONNECTED));
        assertThat(freshSnapshot(1, "a").presences())
                .extracting(Presence::userId)
                .containsExactly(user(1));
    }

    @Test
    void comingBackAfterTheGraceIsAFreshJoin() {
        actor.tell(new WorldCommand.Disconnect(user(2), conn("b")));
        advance(Duration.ofMinutes(11));

        join(2, "b2");

        Presence fresh = presenceOf(snapshotOf("b2"), 2);
        assertThat(fresh.seatId()).isNull();
        assertThat(fresh.position()).isNotEqualTo(STOOL_2);
        assertThat(eventsTo("a")).last().isInstanceOf(FloorEvent.PresenceJoined.class);
    }

    @Test
    void aLateDisconnectOfAReplacedConnectionIsIgnored() {
        join(2, "b2"); // second tab took over (the adapter closes the old socket)
        actor.tell(new WorldCommand.Disconnect(user(2), conn("b")));
        advance(Duration.ofSeconds(30));

        assertThat(eventsTo("a")).isEmpty();
        assertThat(lastReplyTo("b2")).isInstanceOf(WorldReply.Snapshot.class);
        actor.tell(new WorldCommand.Stand(user(2), conn("b2")));
        assertThat(eventsTo("a")).containsExactly(new FloorEvent.SitState(user(2), null));
    }

    @Test
    void aWalkInterruptedByADisconnectStopsTheAvatar() {
        advance(Duration.ofSeconds(1));
        move(1, "a", 48, 60);
        actor.tell(new WorldCommand.Disconnect(user(1), conn("a")));
        tick();

        assertThat(eventsTo("b", FloorEvent.PositionsBatch.class))
                .containsExactly(new FloorEvent.PositionsBatch(
                        List.of(new PositionUpdate(user(1), new WorldPoint(48, 60), Facing.RIGHT, false))));
    }

    @Test
    void resumingWithAChangedProfileBroadcastsAnUpdate() {
        actor.tell(new WorldCommand.Disconnect(user(1), conn("a")));

        actor.tell(new WorldCommand.Join(user(1), profile("new-name"), conn("a2")));

        assertThat(eventsTo("b", FloorEvent.PresenceUpdated.class)).hasSize(2);
        assertThat(eventsTo("b")).last().isEqualTo(new FloorEvent.PresenceUpdated(user(1), profile("new-name")));
        assertThat(presenceOf(snapshotOf("a2"), 1).position()).isEqualTo(SPAWN_A);
    }

    @Test
    void thePeriodicCheckStartsTheGraceForAConnectionThatIsGoneWithoutADisconnect() {
        connections.close(conn("b"));
        advance(settings.checkPeriod());
        actor.tell(new WorldCommand.SendChat(user(1), conn("a"), "hi"));
        assertThat(eventsTo("b")).isEmpty(); // no longer a recipient

        advance(Duration.ofMinutes(9));
        assertThat(eventsTo("a", FloorEvent.PresenceLeft.class)).isEmpty();

        advance(Duration.ofMinutes(2));
        assertThat(eventsTo("a", FloorEvent.PresenceLeft.class))
                .containsExactly(new FloorEvent.PresenceLeft(user(2), LeaveReason.DISCONNECTED));
    }

    @Test
    void startSchedulesTheTickAndTheCheckAndStopCancelsThem() {
        assertThat(scheduler.scheduledCount()).isEqualTo(2);
        assertThat(settings.tickPeriod()).isEqualTo(Duration.ofMillis(50));

        actor.stop();

        assertThat(scheduler.scheduledCount()).isZero();
    }

    @Test
    void afterABootNothingIsInMemorySoAReconnectIsAFreshJoin() {
        // A restarted server has no presences: the grace after boot is trivially satisfied.
        WorldActor rebooted = new WorldActor(
                settings,
                com.jeeklee.loft.world.application.support.WorldFixtures.maps(),
                outbox,
                connections,
                scheduler,
                clock,
                Runnable::run);

        rebooted.tell(new WorldCommand.Join(user(2), profile("u2"), conn("b3")));

        FloorSnapshot snapshot = snapshotOf("b3");
        assertThat(snapshot.presences()).extracting(Presence::userId).containsExactly(user(2));
        assertThat(snapshot.seq()).isEqualTo(1);
    }
}
