package com.jeeklee.loft.world.application.actor;

import static com.jeeklee.loft.world.application.support.WorldFixtures.conn;
import static com.jeeklee.loft.world.application.support.WorldFixtures.profile;
import static com.jeeklee.loft.world.application.support.WorldFixtures.user;

import com.jeeklee.loft.world.application.dto.WorldCommand;
import com.jeeklee.loft.world.application.dto.WorldSettings;
import com.jeeklee.loft.world.application.support.FakeConnections;
import com.jeeklee.loft.world.application.support.RecordingOutbox;
import com.jeeklee.loft.world.application.support.VirtualClock;
import com.jeeklee.loft.world.application.support.VirtualScheduler;
import com.jeeklee.loft.world.application.support.WorldFixtures;
import com.jeeklee.loft.world.domain.event.FloorEvent;
import com.jeeklee.loft.world.domain.event.WorldReply;
import com.jeeklee.loft.world.domain.model.common.Facing;
import com.jeeklee.loft.world.domain.model.common.WorldPoint;
import com.jeeklee.loft.world.domain.model.floor.FloorId;
import com.jeeklee.loft.world.domain.model.floor.FloorSnapshot;
import com.jeeklee.loft.world.domain.model.presence.ConnectionId;
import com.jeeklee.loft.world.domain.model.presence.Presence;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;

/**
 * Drives a {@link WorldActor} on the test thread (same-thread mailbox) with a virtual clock and scheduler: no
 * sleeps, no real threads. Users are numbers, connections are names.
 */
abstract class WorldActorTestBase {

    static final Instant T0 = Instant.parse("2026-11-04T12:00:00Z");

    final VirtualClock clock = new VirtualClock(T0);
    final VirtualScheduler scheduler = new VirtualScheduler(clock);
    final RecordingOutbox outbox = new RecordingOutbox();
    final FakeConnections connections = new FakeConnections();
    final WorldSettings settings = WorldSettings.defaults();
    WorldActor actor;
    private long inputSeq;

    @BeforeEach
    void startActor() {
        actor = new WorldActor(settings, WorldFixtures.maps(), outbox, connections, scheduler, clock, Runnable::run);
        actor.start();
        // R2: floor 2 always exists (the studio directory names it at startup).
        actor.tell(new WorldCommand.LoadDirectory(List.of(), List.of(WorldFixtures.FLOOR_2)));
    }

    void join(int user, String connection) {
        actor.tell(new WorldCommand.Join(user(user), profile("u" + user), conn(connection)));
    }

    long move(int user, String connection, int x, int y) {
        long seq = ++inputSeq;
        actor.tell(new WorldCommand.Move(user(user), conn(connection), new WorldPoint(x, y), Facing.RIGHT, true, seq));
        return seq;
    }

    /**
     * Walks in a straight line from the user's current server position to {@code (x, y)} at walking speed: a move
     * of at most {@value #STEP_PX} px every 50 ms (20 Hz, 4 tiles/s). Fails the test if any step was corrected, so
     * a test that relies on getting somewhere really got there.
     */
    void walk(int user, String connection, int x, int y) {
        walk(user, connection, presenceOf(freshSnapshot(user, connection), user).position(), x, y);
    }

    /** {@link #walk(int, String, int, int)} from a known position, without asking for a snapshot. */
    void walk(int user, String connection, WorldPoint from, int x, int y) {
        int corrections = corrections(connection);
        int steps = (int) Math.ceil(from.distanceTo(new WorldPoint(x, y)) / STEP_PX);
        for (int i = 1; i <= steps; i++) {
            advance(Duration.ofMillis(50));
            move(
                    user,
                    connection,
                    from.x() + (int) Math.round((x - from.x()) * (double) i / steps),
                    from.y() + (int) Math.round((y - from.y()) * (double) i / steps));
        }
        if (corrections(connection) != corrections) {
            throw new AssertionError("walk of user " + user + " to (" + x + ", " + y + ") was corrected");
        }
    }

    static final int STEP_PX = 6;

    int corrections(String connection) {
        return (int) repliesTo(connection).stream()
                .filter(WorldReply.PositionCorrection.class::isInstance)
                .count();
    }

    void advance(Duration duration) {
        scheduler.advance(duration);
    }

    /** Runs exactly one 20 Hz tick. */
    void tick() {
        advance(settings.tickPeriod());
    }

    FloorSnapshot snapshotOf(String connection) {
        List<WorldReply> replies = outbox.repliesTo(conn(connection));
        for (int i = replies.size() - 1; i >= 0; i--) {
            WorldReply reply = replies.get(i);
            if (reply instanceof WorldReply.Snapshot s) {
                return s.snapshot();
            }
            if (reply instanceof WorldReply.FloorChanged f) {
                return f.snapshot();
            }
            if (reply instanceof WorldReply.StudioEntered e) {
                return e.snapshot();
            }
            if (reply instanceof WorldReply.StudioExited e) {
                return e.snapshot();
            }
        }
        throw new AssertionError("no snapshot for " + connection);
    }

    FloorSnapshot freshSnapshot(int user, String connection) {
        actor.tell(new WorldCommand.RequestSnapshot(user(user), conn(connection)));
        return snapshotOf(connection);
    }

    static Presence presenceOf(FloorSnapshot snapshot, int user) {
        return snapshot.presences().stream()
                .filter(p -> p.userId().equals(user(user)))
                .findFirst()
                .orElseThrow(() -> new AssertionError("user " + user + " not in snapshot"));
    }

    List<FloorEvent> eventsTo(String connection) {
        return outbox.eventsTo(conn(connection));
    }

    <T extends FloorEvent> List<T> eventsTo(String connection, Class<T> type) {
        return eventsTo(connection).stream()
                .filter(type::isInstance)
                .map(type::cast)
                .toList();
    }

    List<WorldReply> repliesTo(String connection) {
        return outbox.repliesTo(conn(connection));
    }

    WorldReply lastReplyTo(String connection) {
        return outbox.lastReplyTo(conn(connection));
    }

    long lastSeq(FloorId floor) {
        return outbox.broadcasts().stream()
                .filter(b -> b.scopeKey().equals("floor:" + floor.value()))
                .mapToLong(b -> b.seq())
                .max()
                .orElse(0);
    }

    static ConnectionId c(String name) {
        return conn(name);
    }
}
