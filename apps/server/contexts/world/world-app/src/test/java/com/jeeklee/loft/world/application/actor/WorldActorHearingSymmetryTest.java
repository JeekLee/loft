package com.jeeklee.loft.world.application.actor;

import static com.jeeklee.loft.world.application.support.WorldFixtures.FLOOR_1;
import static com.jeeklee.loft.world.application.support.WorldFixtures.FLOOR_2;
import static com.jeeklee.loft.world.application.support.WorldFixtures.conn;
import static com.jeeklee.loft.world.application.support.WorldFixtures.user;
import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.world.application.command.WorldCommand;
import com.jeeklee.loft.world.application.port.AudibleSet;
import com.jeeklee.loft.world.domain.event.WorldReply;
import com.jeeklee.loft.world.domain.model.common.Facing;
import com.jeeklee.loft.world.domain.model.common.ParticipantId;
import com.jeeklee.loft.world.domain.model.common.WorldPoint;
import com.jeeklee.loft.world.domain.model.floor.FloorId;
import com.jeeklee.loft.world.domain.model.floor.FloorSnapshot;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.stream.LongStream;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Ruling R18: the audible relation is pair-symmetric. Random joins, leaves, disconnects and reconnects, blocks,
 * elevator rides and walks (fixed seeds, so a failure reproduces); after every audible-set cycle the state each
 * client holds (its last {@link AudibleSet}) must agree for every pair: A hears B exactly when B hears A, both on
 * the same floor.
 */
class WorldActorHearingSymmetryTest extends WorldActorTestBase {

    private static final int USERS = 6;
    private static final int ROUNDS = 250;

    /** What the test knows of one user. */
    private static final class Model {
        boolean joined;

        @Nullable
        String connection;

        int connections;
        int disconnectedRounds;
        WorldPoint position = new WorldPoint(0, 0);
        FloorId floor = FLOOR_1;
        int heading;
    }

    private final Map<Integer, Model> model = new HashMap<>();
    private Random random = new Random();

    static LongStream seeds() {
        return LongStream.rangeClosed(1, 25);
    }

    @ParameterizedTest(name = "seed {0}")
    @MethodSource("seeds")
    void every_emitted_state_is_symmetric(long seed) {
        random = new Random(seed);
        for (int u = 1; u <= USERS; u++) {
            model.put(u, new Model());
        }
        for (int round = 0; round < ROUNDS; round++) {
            randomCommand();
            randomCommand();
            for (int step = 0; step < settings.audibleEveryTicks(); step++) {
                advance(Duration.ofMillis(50)); // one tick: some step of every round runs the recompute
                walkOneStep();
            }
            assertSymmetric(seed, round);
        }
    }

    private void randomCommand() {
        int u = 1 + random.nextInt(USERS);
        Model m = model.get(u);
        int other = 1 + random.nextInt(USERS);
        if (!m.joined) {
            if (random.nextInt(3) == 0) {
                m.joined = true;
                connect(u, m);
            }
            return;
        }
        if (m.connection == null) {
            // In the grace: always back well before it ends, so nobody is removed between cycles unseen.
            if (++m.disconnectedRounds > 15 || random.nextInt(4) == 0) {
                connect(u, m);
            }
            return;
        }
        switch (random.nextInt(10)) {
            case 0 -> {
                actor.tell(new WorldCommand.Leave(user(u)));
                m.joined = false;
                m.connection = null;
            }
            case 1 -> {
                actor.tell(new WorldCommand.Disconnect(user(u), conn(m.connection)));
                m.connection = null;
                m.disconnectedRounds = 0;
            }
            case 2 -> actor.tell(new WorldCommand.AddBlock(user(u), user(other)));
            case 3 -> actor.tell(new WorldCommand.RemoveBlock(user(u), user(other)));
            case 4 -> {
                FloorId to = m.floor.equals(FLOOR_1) ? FLOOR_2 : FLOOR_1;
                String c = m.connection;
                actor.tell(new WorldCommand.UseElevator(user(u), conn(c), to));
                if (repliesTo(c).get(repliesTo(c).size() - 1) instanceof WorldReply.FloorChanged changed) {
                    learn(u, m, changed.snapshot());
                }
            }
            case 5 -> {
                if (random.nextBoolean()) {
                    m.heading = random.nextInt(8);
                } else {
                    connect(u, m); // a second tab replaces the live one (no Disconnect)
                }
            }
            case 6 -> {
                // Head for the elevator corner, where riders go.
                m.heading = -1;
            }
            default -> {}
        }
    }

    private void connect(int u, Model m) {
        String c = "u" + u + "-" + ++m.connections;
        join(u, c);
        m.connection = c;
        learn(u, m, snapshotOf(c));
    }

    private void learn(int u, Model m, FloorSnapshot snapshot) {
        m.position = presenceOf(snapshot, u).position();
        m.floor = snapshot.floor().id();
    }

    /** Every connected user moves at most one step; a corrected step puts them where the server says. */
    private void walkOneStep() {
        for (Map.Entry<Integer, Model> entry : model.entrySet()) {
            Model m = entry.getValue();
            if (m.connection == null) {
                continue;
            }
            WorldPoint target = next(m);
            int before = corrections(m.connection);
            actor.tell(new WorldCommand.Move(
                    user(entry.getKey()), conn(m.connection), target, Facing.RIGHT, true, nextInput()));
            List<WorldReply> replies = repliesTo(m.connection);
            if (corrections(m.connection) != before
                    && replies.get(replies.size() - 1) instanceof WorldReply.PositionCorrection fix) {
                m.position = fix.position();
                m.heading = random.nextInt(8);
            } else {
                m.position = target;
            }
        }
    }

    private long input;

    private long nextInput() {
        return ++input;
    }

    private WorldPoint next(Model m) {
        int dx;
        int dy;
        if (m.heading < 0) {
            dx = Integer.signum(32 - m.position.x()) * Math.min(STEP_PX / 2, Math.abs(32 - m.position.x()));
            dy = Integer.signum(224 - m.position.y()) * Math.min(STEP_PX / 2, Math.abs(224 - m.position.y()));
        } else {
            double angle = m.heading * Math.PI / 4;
            dx = (int) Math.round(Math.cos(angle) * (STEP_PX - 2));
            dy = (int) Math.round(Math.sin(angle) * (STEP_PX - 2));
        }
        int x = Math.max(8, Math.min(311, m.position.x() + dx));
        int y = Math.max(8, Math.min(247, m.position.y() + dy));
        return new WorldPoint(x, y);
    }

    private void assertSymmetric(long seed, int round) {
        Map<ParticipantId, Set<ParticipantId>> held = new HashMap<>();
        Map<ParticipantId, Model> present = new HashMap<>();
        for (Map.Entry<Integer, Model> entry : model.entrySet()) {
            // Ruling R19: someone in the disconnect grace holds no set and nobody hears them.
            if (!entry.getValue().joined || entry.getValue().connection == null) {
                continue;
            }
            ParticipantId id = user(entry.getKey());
            present.put(id, entry.getValue());
            List<AudibleSet> sets = outbox.audibleSetsOf(id);
            held.put(id, sets.isEmpty() ? Set.of() : sets.get(sets.size() - 1).audible());
        }
        for (Map.Entry<ParticipantId, Set<ParticipantId>> a : held.entrySet()) {
            for (ParticipantId b : a.getValue()) {
                String where = "seed " + seed + " round " + round + ": " + a.getKey() + " hears " + b;
                assertThat(present)
                        .as(where + " who is in the world and connected")
                        .containsKey(b);
                assertThat(held.get(b)).as(where + ", so the other way round").contains(a.getKey());
                assertThat(present.get(b).floor)
                        .as(where + " on the same floor")
                        .isEqualTo(present.get(a.getKey()).floor);
            }
        }
    }
}
