package com.jeeklee.loft.world.application.actor;

import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.world.application.support.RecordingOutbox;
import com.jeeklee.loft.world.application.support.WorldFixtures;
import com.jeeklee.loft.world.domain.event.FloorEvent;
import com.jeeklee.loft.world.domain.event.WorldReply;
import com.jeeklee.loft.world.domain.model.common.Facing;
import com.jeeklee.loft.world.domain.model.common.ParticipantId;
import com.jeeklee.loft.world.domain.model.common.Seat;
import com.jeeklee.loft.world.domain.model.common.WorldPoint;
import com.jeeklee.loft.world.domain.model.floor.FloorId;
import com.jeeklee.loft.world.domain.model.floor.FloorSnapshot;
import com.jeeklee.loft.world.domain.model.presence.Presence;
import com.jeeklee.loft.world.domain.model.presence.Profile;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/**
 * What a well-behaved client would show: it replaces its state with every Snapshot/FloorChanged, then applies
 * only events with {@code seq > snapshot.seq} and asserts they arrive without a gap or a repeat (RF3).
 */
final class ClientMirror {

    record Seen(
            WorldPoint position,
            Facing facing,
            boolean moving,
            @Nullable String seatId,
            Profile profile) {
        static Seen of(Presence p) {
            return new Seen(p.position(), p.facing(), p.moving(), p.seatId(), p.profile());
        }
    }

    private final Map<ParticipantId, Seen> people = new LinkedHashMap<>();
    private final Map<String, Seat> seats = new HashMap<>();
    private long lastSeq = -1;
    private @Nullable FloorId floor;

    ClientMirror() {
        WorldFixtures.floors().get(0).seats().forEach(s -> seats.put(s.id(), s));
    }

    static ClientMirror replay(List<RecordingOutbox.Delivery> deliveries) {
        ClientMirror mirror = new ClientMirror();
        for (RecordingOutbox.Delivery delivery : deliveries) {
            switch (delivery) {
                case RecordingOutbox.Direct(WorldReply.Snapshot(FloorSnapshot s)) -> mirror.reset(s);
                case RecordingOutbox.Direct(WorldReply.FloorChanged f) -> mirror.reset(f.snapshot());
                case RecordingOutbox.Direct d -> {}
                case RecordingOutbox.Event e -> mirror.apply(e.broadcast().floor(), e.seq(), e.event());
            }
        }
        return mirror;
    }

    Map<ParticipantId, Seen> people() {
        return people;
    }

    static Map<ParticipantId, Seen> stateOf(FloorSnapshot snapshot) {
        Map<ParticipantId, Seen> out = new LinkedHashMap<>();
        snapshot.presences().forEach(p -> out.put(p.userId(), Seen.of(p)));
        return out;
    }

    private void reset(FloorSnapshot snapshot) {
        people.clear();
        people.putAll(stateOf(snapshot));
        lastSeq = snapshot.seq();
        floor = snapshot.floor().id();
    }

    private void apply(FloorId eventFloor, long seq, FloorEvent event) {
        if (!eventFloor.equals(floor) || seq <= lastSeq) {
            return; // other floor (scope check), before the first snapshot, or already in the snapshot
        }
        assertThat(seq).as("no gap after %d", lastSeq).isEqualTo(lastSeq + 1);
        lastSeq = seq;
        switch (event) {
            case FloorEvent.PresenceJoined(Presence p) -> {
                assertThat(people).as("duplicate join").doesNotContainKey(p.userId());
                people.put(p.userId(), Seen.of(p));
            }
            case FloorEvent.PresenceLeft left -> {
                assertThat(people).as("leave of a stranger").containsKey(left.userId());
                people.remove(left.userId());
            }
            case FloorEvent.PresenceUpdated u -> {
                Seen s = people.get(u.userId());
                people.put(u.userId(), new Seen(s.position(), s.facing(), s.moving(), s.seatId(), u.profile()));
            }
            case FloorEvent.PositionsBatch batch ->
                batch.positions().forEach(pos -> {
                    Seen s = people.get(pos.userId());
                    people.put(
                            pos.userId(),
                            new Seen(pos.position(), pos.facing(), pos.moving(), s.seatId(), s.profile()));
                });
            case FloorEvent.SitState(ParticipantId user, String seatId) -> {
                Seen s = people.get(user);
                if (seatId == null) {
                    people.put(user, new Seen(s.position(), s.facing(), s.moving(), null, s.profile()));
                } else {
                    Seat seat = seats.get(seatId);
                    people.put(user, new Seen(seat.point(), seat.facing(), false, seatId, s.profile()));
                }
            }
            case FloorEvent.ChatBubble c -> {}
            case FloorEvent.EmoteShown e -> {}
            case FloorEvent.SlotUpdated e -> {}
            case FloorEvent.StudioUpdated e -> {}
            case FloorEvent.StudioNeonChanged e -> {}
        }
    }
}
