package com.jeeklee.loft.world.application.port;

import com.jeeklee.loft.world.domain.event.FloorEvent;
import com.jeeklee.loft.world.domain.model.ConnectionId;
import com.jeeklee.loft.world.domain.model.FloorId;
import com.jeeklee.loft.world.domain.model.ParticipantId;
import java.util.List;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/**
 * One floor-scoped broadcast, or (M4) one studio-room-scoped broadcast: {@code room} is then the room, {@code seq}
 * counts per room and {@code floor} is the floor the studio's door is on (the room's FloorInfo id); the wire scope is
 * {@code Scope{world_id, studio_id}}. Everything below applies to a room as to a floor.
 *
 * <p>A {@link FloorEvent#sequenced() sequenced} event has the floor's next seq ({@code >= 1}) and goes to every
 * connection joined to the floor at that moment, the sender included (no floor seq is skipped for anyone on the
 * floor), so {@code excluded} is empty.
 *
 * <p>A speech bubble or emote is not sequenced (Ruling R3): the actor sends it with {@code seq = 0} (the record does
 * not insist, so adapter tests that predate R3 still build) and it skips the people in a blocked pair with the
 * sender. {@code excluded} names them and {@code recipients} already leaves their connections out, so
 * the adapter builds the frame once and sends it to {@code recipients} only.
 */
public record FloorBroadcast(
        FloorId floor,
        long seq,
        FloorEvent event,
        List<ConnectionId> recipients,
        Set<ParticipantId> excluded,
        @Nullable RoomId room) {

    public FloorBroadcast {
        if (event.sequenced() && seq < 1) {
            throw new IllegalArgumentException("A sequenced broadcast's seq starts at 1");
        }
        if (seq < 0) {
            throw new IllegalArgumentException("Negative seq");
        }
        if (event.sequenced() && !excluded.isEmpty()) {
            throw new IllegalArgumentException("A sequenced broadcast reaches the whole floor");
        }
        recipients = List.copyOf(recipients);
        excluded = Set.copyOf(excluded);
    }

    /**
     * The scope this broadcast's seq counts in: {@code "studio:<id>"} for a room, {@code "floor:<id>"} for a floor.
     *
     * @apiNote A room broadcast keeps the studio's floor in {@link #floor()} (the room's FloorInfo id), so anything
     *     that orders, groups or checks seqs must key on this, never on {@code floor()} alone, or floor and room seqs
     *     mix.
     */
    public String scopeKey() {
        RoomId r = room;
        return r == null ? "floor:" + floor.value() : "studio:" + r.studioId();
    }

    /** A floor (not room) broadcast. */
    public FloorBroadcast(
            FloorId floor, long seq, FloorEvent event, List<ConnectionId> recipients, Set<ParticipantId> excluded) {
        this(floor, seq, event, recipients, excluded, null);
    }

    /** A floor broadcast that excludes nobody. */
    public FloorBroadcast(FloorId floor, long seq, FloorEvent event, List<ConnectionId> recipients) {
        this(floor, seq, event, recipients, Set.of(), null);
    }
}
