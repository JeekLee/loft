package com.jeeklee.loft.world.application.actor;

import static com.jeeklee.loft.world.application.support.WorldFixtures.FLOOR_1;
import static com.jeeklee.loft.world.application.support.WorldFixtures.SPAWN_A;
import static com.jeeklee.loft.world.application.support.WorldFixtures.SPAWN_B;
import static com.jeeklee.loft.world.application.support.WorldFixtures.conn;
import static com.jeeklee.loft.world.application.support.WorldFixtures.profile;
import static com.jeeklee.loft.world.application.support.WorldFixtures.user;
import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.world.application.command.WorldCommand;
import com.jeeklee.loft.world.domain.event.FloorEvent;
import com.jeeklee.loft.world.domain.event.WorldReply;
import com.jeeklee.loft.world.domain.exception.WorldErrorCode;
import com.jeeklee.loft.world.domain.model.floor.FloorSnapshot;
import com.jeeklee.loft.world.domain.model.presence.LeaveReason;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class WorldActorJoinTest extends WorldActorTestBase {

    @Test
    void joinPlacesTheUserOnFloorOneAtASpawnAndRepliesWithASnapshot() {
        join(1, "a");

        FloorSnapshot snapshot = snapshotOf("a");
        assertThat(snapshot.floor().id()).isEqualTo(FLOOR_1);
        assertThat(snapshot.floor().mapId()).isEqualTo("hall-1f");
        assertThat(snapshot.self()).isEqualTo(user(1));
        assertThat(presenceOf(snapshot, 1).position()).isEqualTo(SPAWN_A);
        assertThat(presenceOf(snapshot, 1).profile()).isEqualTo(profile("u1"));
    }

    @Test
    void theJoinEventIsSequencedBeforeTheSnapshotAndReachesEveryoneOnTheFloorIncludingTheJoiner() {
        join(1, "a");
        join(2, "b");

        // R16: no sender exclusion; the snapshot is taken after the join event, so it contains the joiner.
        assertThat(eventsTo("a"))
                .containsExactly(
                        new FloorEvent.PresenceJoined(presenceOf(snapshotOf("a"), 1)),
                        new FloorEvent.PresenceJoined(presenceOf(snapshotOf("b"), 2)));
        assertThat(eventsTo("b")).containsExactly(new FloorEvent.PresenceJoined(presenceOf(snapshotOf("b"), 2)));
        assertThat(snapshotOf("b").seq()).isEqualTo(2);
        assertThat(snapshotOf("b").presences()).hasSize(2);
    }

    @Test
    void aSecondJoinerGetsAFreeSpawn() {
        join(1, "a");
        join(2, "b");

        assertThat(presenceOf(snapshotOf("b"), 2).position()).isEqualTo(SPAWN_B);
    }

    @Test
    void joiningAgainOnTheSameConnectionOnlyResendsTheSnapshot() {
        join(1, "a");
        int broadcasts = outbox.broadcasts().size();

        join(1, "a");

        assertThat(outbox.broadcasts()).hasSize(broadcasts);
        assertThat(repliesTo("a")).hasSize(2).allMatch(WorldReply.Snapshot.class::isInstance);
    }

    @Test
    void theFiftyFirstPersonIsRejectedAndNothingIsBroadcast() {
        for (int n = 1; n <= 50; n++) {
            join(n, "c" + n);
        }
        actor.tell(new WorldCommand.SetAway(user(3), conn("c3"), true));
        actor.tell(new WorldCommand.Disconnect(user(4), conn("c4")));
        advance(Duration.ofMinutes(9));
        int broadcasts = outbox.broadcasts().size();
        join(51, "c51");

        assertThat(lastReplyTo("c51")).isEqualTo(new WorldReply.Rejected(WorldErrorCode.WORLD_FULL));
        assertThat(outbox.broadcasts()).hasSize(broadcasts);
        // Someone already inside may still reconnect while the building is full.
        join(7, "c7-new");
        assertThat(lastReplyTo("c7-new")).isInstanceOf(WorldReply.Snapshot.class);
    }

    @Test
    void aFreedPlaceCanBeTakenAgain() {
        for (int n = 1; n <= 50; n++) {
            join(n, "c" + n);
        }
        actor.tell(new WorldCommand.Leave(user(3)));

        join(51, "c51");

        assertThat(lastReplyTo("c51")).isInstanceOf(WorldReply.Snapshot.class);
    }

    @Test
    void leaveRemovesThePresenceAtOnce() {
        join(1, "a");
        join(2, "b");

        actor.tell(new WorldCommand.Leave(user(2)));

        assertThat(eventsTo("a")).last().isEqualTo(new FloorEvent.PresenceLeft(user(2), LeaveReason.REMOVED));
        assertThat(freshSnapshot(1, "a").presences())
                .extracting(p -> p.userId())
                .containsExactly(user(1));
    }

    @Test
    void commandsFromAConnectionThatHasNotJoinedAreRejected() {
        join(1, "a");

        actor.tell(new WorldCommand.RequestSnapshot(user(1), conn("stranger")));
        actor.tell(new WorldCommand.SendChat(user(9), conn("nobody"), "hi"));

        assertThat(lastReplyTo("stranger")).isEqualTo(new WorldReply.Rejected(WorldErrorCode.NOT_JOINED));
        assertThat(lastReplyTo("nobody")).isEqualTo(new WorldReply.Rejected(WorldErrorCode.NOT_JOINED));
    }

    @Test
    void commandsAreEnqueuedOnTheMailboxAndRunOnlyThere() {
        List<Runnable> mailbox = new ArrayList<>();
        WorldActor queued = new WorldActor(
                settings,
                com.jeeklee.loft.world.application.support.WorldFixtures.maps(),
                outbox,
                connections,
                scheduler,
                clock,
                mailbox::add);

        queued.tell(new WorldCommand.Join(user(1), profile("u1"), conn("q")));

        assertThat(outbox.repliesTo(conn("q"))).isEmpty();
        mailbox.forEach(Runnable::run);
        assertThat(outbox.repliesTo(conn("q"))).hasSize(1);
    }
}
