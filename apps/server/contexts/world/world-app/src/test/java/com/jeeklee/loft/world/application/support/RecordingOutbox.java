package com.jeeklee.loft.world.application.support;

import com.jeeklee.loft.world.application.port.AudibleSet;
import com.jeeklee.loft.world.application.port.FloorBroadcast;
import com.jeeklee.loft.world.application.port.WorldOutbox;
import com.jeeklee.loft.world.domain.event.FloorEvent;
import com.jeeklee.loft.world.domain.event.WorldReply;
import com.jeeklee.loft.world.domain.model.presence.ConnectionId;
import com.jeeklee.loft.world.domain.model.common.ParticipantId;
import java.util.ArrayList;
import java.util.List;

/** Records everything the actor sends, in order, and shows it per connection like a socket would. */
public final class RecordingOutbox implements WorldOutbox {

    /** One delivery to one connection: a direct reply (seq 0) or a broadcast event. */
    public sealed interface Delivery {}

    public record Direct(WorldReply reply) implements Delivery {}

    public record Event(FloorBroadcast broadcast) implements Delivery {
        public long seq() {
            return broadcast.seq();
        }

        public FloorEvent event() {
            return broadcast.event();
        }
    }

    private final List<Object> log = new ArrayList<>();

    @Override
    public void reply(ConnectionId to, WorldReply reply) {
        log.add(new Addressed(to, new Direct(reply)));
    }

    @Override
    public void broadcast(FloorBroadcast broadcast) {
        log.add(broadcast);
    }

    @Override
    public void performState(com.jeeklee.loft.world.application.port.PerformState state) {
        log.add(state);
    }

    @Override
    public void audibleSet(AudibleSet update) {
        log.add(update);
    }

    @Override
    public void stageChanged(com.jeeklee.loft.world.application.port.StageChange change) {
        log.add(change);
    }

    public List<com.jeeklee.loft.world.application.port.StageChange> stageChanges() {
        return log.stream()
                .filter(com.jeeklee.loft.world.application.port.StageChange.class::isInstance)
                .map(com.jeeklee.loft.world.application.port.StageChange.class::cast)
                .toList();
    }

    public List<com.jeeklee.loft.world.application.port.PerformState> performStates() {
        return log.stream()
                .filter(com.jeeklee.loft.world.application.port.PerformState.class::isInstance)
                .map(com.jeeklee.loft.world.application.port.PerformState.class::cast)
                .toList();
    }

    /** Every audible set sent, in order. */
    public List<AudibleSet> audibleSets() {
        return log.stream()
                .filter(AudibleSet.class::isInstance)
                .map(AudibleSet.class::cast)
                .toList();
    }

    /** The audible sets sent for {@code listener}, in order. */
    public List<AudibleSet> audibleSetsOf(ParticipantId listener) {
        return audibleSets().stream().filter(a -> a.listener().equals(listener)).toList();
    }

    public List<FloorBroadcast> broadcasts() {
        return log.stream()
                .filter(FloorBroadcast.class::isInstance)
                .map(FloorBroadcast.class::cast)
                .toList();
    }

    /** What {@code connection} received, in order. */
    public List<Delivery> receivedBy(ConnectionId connection) {
        List<Delivery> out = new ArrayList<>();
        for (Object entry : log) {
            if (entry instanceof Addressed(ConnectionId to, Direct direct) && to.equals(connection)) {
                out.add(direct);
            } else if (entry instanceof FloorBroadcast b && b.recipients().contains(connection)) {
                out.add(new Event(b));
            }
        }
        return out;
    }

    public List<WorldReply> repliesTo(ConnectionId connection) {
        return receivedBy(connection).stream()
                .filter(Direct.class::isInstance)
                .map(d -> ((Direct) d).reply())
                .toList();
    }

    public List<FloorEvent> eventsTo(ConnectionId connection) {
        return receivedBy(connection).stream()
                .filter(Event.class::isInstance)
                .map(d -> ((Event) d).event())
                .toList();
    }

    public WorldReply lastReplyTo(ConnectionId connection) {
        List<WorldReply> replies = repliesTo(connection);
        if (replies.isEmpty()) {
            throw new AssertionError("no reply to " + connection);
        }
        return replies.get(replies.size() - 1);
    }

    /** Everything sent since the last {@link #clear}, of any kind. */
    public List<Object> all() {
        return List.copyOf(log);
    }

    public void clear() {
        log.clear();
    }

    private record Addressed(ConnectionId to, Direct direct) {}
}
