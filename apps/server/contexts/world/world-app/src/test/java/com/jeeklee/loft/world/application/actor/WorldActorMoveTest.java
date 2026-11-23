package com.jeeklee.loft.world.application.actor;

import static com.jeeklee.loft.world.application.support.WorldFixtures.FLOOR_1;
import static com.jeeklee.loft.world.application.support.WorldFixtures.SPAWN_A;
import static com.jeeklee.loft.world.application.support.WorldFixtures.conn;
import static com.jeeklee.loft.world.application.support.WorldFixtures.user;
import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.world.application.command.WorldCommand;
import com.jeeklee.loft.world.application.port.FloorBroadcast;
import com.jeeklee.loft.world.application.support.WorldFixtures;
import com.jeeklee.loft.world.domain.event.FloorEvent;
import com.jeeklee.loft.world.domain.event.WorldReply;
import com.jeeklee.loft.world.domain.exception.WorldErrorCode;
import com.jeeklee.loft.world.domain.model.common.Facing;
import com.jeeklee.loft.world.domain.model.common.WorldPoint;
import com.jeeklee.loft.world.domain.model.presence.PositionUpdate;
import com.jeeklee.loft.world.domain.model.presence.Presence;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class WorldActorMoveTest extends WorldActorTestBase {

    @BeforeEach
    void joinTwo() {
        join(1, "a");
        join(2, "b");
        outbox.clear();
    }

    @Test
    void anAcceptedMoveIsBroadcastAtTheNextTickOnly() {
        advance(Duration.ofSeconds(1));
        outbox.clear();
        move(1, "a", 48, 108);

        assertThat(outbox.broadcasts()).isEmpty();
        assertThat(repliesTo("a")).isEmpty();

        tick();

        assertThat(eventsTo("b"))
                .containsExactly(new FloorEvent.PositionsBatch(
                        List.of(new PositionUpdate(user(1), new WorldPoint(48, 108), Facing.RIGHT, true))));
        // The mover gets the batch too: every floor member sees every seq.
        assertThat(eventsTo("a")).hasSize(1);
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({
        "too fast, 48, 248, 1000",
        "into a wall, 176, 48, 2000",
        "through a wall, 200, 48, 2000",
        "out of bounds left, -1, 48, 2000",
        "out of bounds right, 320, 48, 2000",
        "out of bounds down, 48, 256, 2000",
    })
    void aRejectedMoveIsCorrectedToTheServerPositionAndNeverBroadcast(String why, int x, int y, long waitMs) {
        if (why.equals("through a wall")) {
            walk(1, "a", 150, 48);
            tick();
        }
        Presence before = presenceOf(freshSnapshot(1, "a"), 1);
        advance(Duration.ofMillis(waitMs));
        outbox.clear();

        long inputSeq = move(1, "a", x, y);
        tick();

        assertThat(repliesTo("a"))
                .containsExactly(new WorldReply.PositionCorrection(before.position(), before.facing(), inputSeq));
        assertThat(outbox.broadcasts()).isEmpty();
        assertThat(presenceOf(freshSnapshot(2, "b"), 1).position()).isEqualTo(before.position());
    }

    // --- speed budget (R28): refill 153.6 px/s, burst 76.8 px

    @Test
    void manyTinyMovesCannotOutrunTheBudget() {
        advance(Duration.ofSeconds(1)); // budget full: 76.8 px
        WorldPoint server = presenceOf(freshSnapshot(1, "a"), 1).position();

        // 60 moves of 16 px, 1 ms apart, straight down the open column x = 48 (the client claims 960 px in 60 ms).
        int accepted = 0;
        for (int i = 1; i <= 12; i++) {
            advance(Duration.ofMillis(1));
            int before = corrections("a");
            move(1, "a", 48, 48 + 16 * i);
            if (corrections("a") == before) {
                accepted++;
            }
        }
        for (int i = 13; i <= 60; i++) {
            advance(Duration.ofMillis(1));
            move(1, "a", 48, Math.min(240, 48 + 16 * i));
        }

        // Only the burst (76.8 px) plus ~0.15 px/ms of refill is ever covered: 4 steps of 16 px, then every later
        // claim is farther from the server position than the refill can reach.
        assertThat(accepted).isEqualTo(4);
        assertThat(presenceOf(freshSnapshot(1, "a"), 1).position()).isEqualTo(new WorldPoint(server.x(), 112));
    }

    @Test
    void idleTimeBanksNoMoreThanOneBurst() {
        advance(Duration.ofSeconds(60));

        move(1, "a", 48, 48 + 77);
        assertThat(lastReplyTo("a")).isInstanceOf(WorldReply.PositionCorrection.class);

        int before = corrections("a");
        move(1, "a", 48, 48 + 76);
        assertThat(corrections("a")).isEqualTo(before);
    }

    @Test
    void aResumeAfterTheGraceStartsWithAnEmptyBudget() {
        actor.tell(new WorldCommand.Disconnect(user(1), conn("a")));
        advance(Duration.ofSeconds(9));
        join(1, "a2");

        move(1, "a2", 48, 60);

        assertThat(lastReplyTo("a2")).isInstanceOf(WorldReply.PositionCorrection.class);
        advance(Duration.ofMillis(100)); // 15.4 px refilled
        int before = corrections("a2");
        move(1, "a2", 48, 60);
        assertThat(corrections("a2")).isEqualTo(before);
    }

    @Test
    void walkingAtTwentyHertzIsAcceptedEvenWhenTwoMovesArriveTogether() {
        advance(Duration.ofMillis(50));
        for (int i = 1; i <= 30; i++) {
            if (i % 5 == 0) {
                // network bunching: this move arrives together with the previous one, no time in between
                move(1, "a", 48, 48 + 6 * i);
            } else {
                advance(Duration.ofMillis(50));
                move(1, "a", 48, 48 + 6 * i);
            }
        }
        assertThat(corrections("a")).isZero();
    }

    @Test
    void movesSentEveryFiftyMillisAtWalkingSpeedAreAllAccepted() {
        // 4 tiles/s at 20 Hz = 6.4 px per message, diagonal included.
        for (int i = 1; i <= 20; i++) {
            advance(Duration.ofMillis(50));
            move(1, "a", 48 + i * 3, 48 + i * 3);
        }
        // Nothing refused (the elevator list hint after the join, M4, is not about moves).
        assertThat(repliesTo("a").stream().filter(r -> !(r instanceof WorldReply.FloorsChanged)))
                .isEmpty();
    }

    @Test
    void aRepeatedIdenticalMoveIsNotBatchedAgain() {
        advance(Duration.ofSeconds(1));
        move(1, "a", 48, 60);
        tick();
        outbox.clear();

        move(1, "a", 48, 60); // same position, facing and moving flag
        tick();

        assertThat(outbox.broadcasts()).isEmpty();
        assertThat(repliesTo("a")).isEmpty();
    }

    @Test
    void anElevatorRideReachesTheOutboxAsOneOrderedTransition() {
        // All-or-nothing: the elevator's leave (old floor) reaches the outbox only together with the rest of the
        // transition, after the membership change; recipients were fixed when the event was sequenced.
        walk(1, "a", 32, 224);
        outbox.clear();
        actor.tell(new WorldCommand.UseElevator(user(1), conn("a"), WorldFixtures.FLOOR_2));

        List<FloorBroadcast> sent = outbox.broadcasts();
        assertThat(sent)
                .extracting(b -> b.event().getClass().getSimpleName())
                .containsExactly("PresenceLeft", "PresenceJoined");
        assertThat(sent.get(0).recipients()).contains(conn("a"), conn("b"));
        assertThat(lastReplyTo("a")).isInstanceOf(WorldReply.FloorChanged.class);
    }

    @Test
    void facingNullKeepsTheCurrentFacing() {
        advance(Duration.ofSeconds(1));
        actor.tell(new WorldCommand.Move(user(1), conn("a"), new WorldPoint(48, 60), Facing.LEFT, true, 1));
        actor.tell(new WorldCommand.Move(user(1), conn("a"), new WorldPoint(48, 62), null, false, 2));
        assertThat(presenceOf(freshSnapshot(1, "a"), 1).facing()).isEqualTo(Facing.LEFT);
        assertThat(presenceOf(freshSnapshot(1, "a"), 1).moving()).isFalse();
    }

    @Test
    void aMoveFromAnUnjoinedConnectionIsRejected() {
        actor.tell(new WorldCommand.Move(user(1), conn("old-tab"), new WorldPoint(48, 60), Facing.LEFT, true, 1));

        assertThat(lastReplyTo("old-tab")).isEqualTo(new WorldReply.Rejected(WorldErrorCode.NOT_JOINED));
        assertThat(presenceOf(freshSnapshot(1, "a"), 1).position()).isEqualTo(SPAWN_A);
    }

    @Test
    void ticksCoalesceMovesIntoOneBatchWithOnlyThePeopleWhoMoved() {
        join(3, "c");
        advance(Duration.ofSeconds(1));
        tick();
        outbox.clear();

        move(1, "a", 48, 60);
        move(1, "a", 48, 64);
        move(1, "a", 48, 70);
        move(2, "b", 80, 60);
        tick();

        List<FloorBroadcast> batches = outbox.broadcasts();
        assertThat(batches).hasSize(1);
        assertThat(batches.get(0).floor()).isEqualTo(FLOOR_1);
        assertThat(batches.get(0).event())
                .isEqualTo(new FloorEvent.PositionsBatch(List.of(
                        new PositionUpdate(user(1), new WorldPoint(48, 70), Facing.RIGHT, true),
                        new PositionUpdate(user(2), new WorldPoint(80, 60), Facing.RIGHT, true))));
        assertThat(batches.get(0).recipients()).containsExactlyInAnyOrder(conn("a"), conn("b"), conn("c"));

        tick();
        assertThat(outbox.broadcasts()).hasSize(1);
    }
}
