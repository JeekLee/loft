package com.jeeklee.loft.world.application.actor;

import static com.jeeklee.loft.world.application.support.WorldFixtures.conn;
import static com.jeeklee.loft.world.application.support.WorldFixtures.profile;
import static com.jeeklee.loft.world.application.support.WorldFixtures.user;

import com.jeeklee.loft.world.application.command.WorldCommand;
import com.jeeklee.loft.world.application.support.FakeConnections;
import com.jeeklee.loft.world.application.support.RecordingOutbox;
import com.jeeklee.loft.world.application.support.VirtualClock;
import com.jeeklee.loft.world.application.support.VirtualScheduler;
import com.jeeklee.loft.world.application.support.WorldFixtures;
import com.jeeklee.loft.world.domain.event.FloorEvent;
import com.jeeklee.loft.world.domain.event.WorldReply;
import com.jeeklee.loft.world.domain.model.ConnectionId;
import com.jeeklee.loft.world.domain.model.Facing;
import com.jeeklee.loft.world.domain.model.FloorId;
import com.jeeklee.loft.world.domain.model.FloorSnapshot;
import com.jeeklee.loft.world.domain.model.Presence;
import com.jeeklee.loft.world.domain.model.WorldPoint;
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
        actor = new WorldActor(settings, WorldFixtures.floors(), outbox, connections, scheduler, clock, Runnable::run);
        actor.start();
    }

    void join(int user, String connection) {
        actor.tell(new WorldCommand.Join(user(user), profile("u" + user), conn(connection)));
    }

    long move(int user, String connection, int x, int y) {
        long seq = ++inputSeq;
        actor.tell(new WorldCommand.Move(user(user), conn(connection), new WorldPoint(x, y), Facing.RIGHT, true, seq));
        return seq;
    }

    /** Waits long enough to walk from where the user is to {@code (x, y)}, then moves there in one step. */
    void walk(int user, String connection, int x, int y) {
        advance(Duration.ofSeconds(2));
        move(user, connection, x, y);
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
                .filter(b -> b.floor().equals(floor))
                .mapToLong(b -> b.seq())
                .max()
                .orElse(0);
    }

    static ConnectionId c(String name) {
        return conn(name);
    }
}
