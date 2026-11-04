package com.jeeklee.loft.world.application.actor;

import static com.jeeklee.loft.world.application.support.WorldFixtures.FLOOR_1;
import static com.jeeklee.loft.world.application.support.WorldFixtures.SPAWN_A;
import static com.jeeklee.loft.world.application.support.WorldFixtures.conn;
import static com.jeeklee.loft.world.application.support.WorldFixtures.user;
import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.world.application.command.WorldCommand;
import com.jeeklee.loft.world.application.port.FloorBroadcast;
import com.jeeklee.loft.world.domain.event.FloorEvent;
import com.jeeklee.loft.world.domain.event.WorldReply;
import com.jeeklee.loft.world.domain.exception.WorldErrorCode;
import com.jeeklee.loft.world.domain.model.Facing;
import com.jeeklee.loft.world.domain.model.PositionUpdate;
import com.jeeklee.loft.world.domain.model.Presence;
import com.jeeklee.loft.world.domain.model.WorldPoint;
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
        move(1, "a", 48, 150);

        assertThat(outbox.broadcasts()).isEmpty();
        assertThat(repliesTo("a")).isEmpty();

        tick();

        assertThat(eventsTo("b"))
                .containsExactly(new FloorEvent.PositionsBatch(
                        List.of(new PositionUpdate(user(1), new WorldPoint(48, 150), Facing.RIGHT, true))));
        // The mover gets the batch too: every floor member sees every seq.
        assertThat(eventsTo("a")).hasSize(1);
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({
        "too fast, 48, 248, 1000",
        "teleport, 300, 240, 0",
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

    @Test
    void speedIsMeasuredFromTheLastAcceptedPositionAndTime() {
        advance(Duration.ofSeconds(1));
        move(1, "a", 48, 150); // accepted at T0+1s
        move(1, "a", 48, 200); // 50 px after 0 s: rejected
        assertThat(lastReplyTo("a")).isInstanceOf(WorldReply.PositionCorrection.class);
        assertThat(((WorldReply.PositionCorrection) lastReplyTo("a")).position())
                .isEqualTo(new WorldPoint(48, 150));

        advance(Duration.ofMillis(300)); // 300 ms later 50 px is fine (allowed ~62 px)
        int replies = repliesTo("a").size();
        move(1, "a", 48, 200);
        assertThat(repliesTo("a")).hasSize(replies);
    }

    @Test
    void movesSentEveryFiftyMillisAtWalkingSpeedAreAllAccepted() {
        // 4 tiles/s at 20 Hz = 6.4 px per message, diagonal included.
        for (int i = 1; i <= 20; i++) {
            advance(Duration.ofMillis(50));
            move(1, "a", 48 + i * 3, 48 + i * 3);
        }
        assertThat(repliesTo("a")).isEmpty();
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
