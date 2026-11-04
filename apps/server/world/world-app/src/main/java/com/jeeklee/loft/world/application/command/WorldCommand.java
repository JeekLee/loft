package com.jeeklee.loft.world.application.command;

import com.jeeklee.loft.world.domain.model.ConnectionId;
import com.jeeklee.loft.world.domain.model.EmoteKind;
import com.jeeklee.loft.world.domain.model.Facing;
import com.jeeklee.loft.world.domain.model.FloorId;
import com.jeeklee.loft.world.domain.model.ParticipantId;
import com.jeeklee.loft.world.domain.model.Profile;
import com.jeeklee.loft.world.domain.model.WorldPoint;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/**
 * Everything the world actor does starts as one of these, processed one at a time on the actor's mailbox. Client
 * commands name the user and the connection they came from; a command from a connection that is not the user's
 * current one is refused with {@code WLD-002}.
 */
public sealed interface WorldCommand {

    /** Enter the world, or reconnect (resume within the grace), or re-ask for the snapshot. */
    record Join(ParticipantId userId, Profile profile, ConnectionId connection) implements WorldCommand {}

    /** The connection closed: the presence stays for the grace period. Ignored for a replaced connection. */
    record Disconnect(ParticipantId userId, ConnectionId connection) implements WorldCommand {}

    /** Remove the presence now (signed out, account deleted): PresenceLeft(REMOVED). */
    record Leave(ParticipantId userId) implements WorldCommand {}

    /**
     * Move intent: the client's predicted feet position. {@code facing} null keeps the current facing (protocol
     * UNSPECIFIED); {@code inputSeq} is echoed in a correction.
     */
    record Move(
            ParticipantId userId,
            ConnectionId connection,
            WorldPoint position,
            @Nullable Facing facing,
            boolean moving,
            long inputSeq)
            implements WorldCommand {}

    record UseElevator(ParticipantId userId, ConnectionId connection, FloorId floor) implements WorldCommand {}

    record SendChat(ParticipantId userId, ConnectionId connection, String text) implements WorldCommand {}

    record SendEmote(ParticipantId userId, ConnectionId connection, EmoteKind kind) implements WorldCommand {}

    record Sit(ParticipantId userId, ConnectionId connection, String seatId) implements WorldCommand {}

    record Stand(ParticipantId userId, ConnectionId connection) implements WorldCommand {}

    record RequestSnapshot(ParticipantId userId, ConnectionId connection) implements WorldCommand {}

    /** The elevator's floor list; any connection may ask. */
    record ListFloors(ConnectionId connection) implements WorldCommand {}

    /** Name, tag or look changed (from identity events). Ignored when the user is not in the world. */
    record UpdateProfile(ParticipantId userId, Profile profile) implements WorldCommand {}

    /**
     * Everyone {@code userId} has blocked (Ruling R4), replacing what the actor held for them. The adapter sends it
     * before (or with) each Join, read from moderation; it may come before the Join, and is dropped when the user
     * leaves the world. Blocks are mutual for hearing and bubbles (R8): a pair is blocked when either side blocked.
     */
    record SetBlocks(ParticipantId userId, Set<ParticipantId> blocked) implements WorldCommand {
        public SetBlocks {
            blocked = Set.copyOf(blocked);
        }
    }

    /** {@code blocker} blocked {@code blocked} (moderation, after commit). Idempotent. */
    record AddBlock(ParticipantId blocker, ParticipantId blocked) implements WorldCommand {}

    /** {@code blocker} unblocked {@code blocked} (moderation, after commit). Idempotent. */
    record RemoveBlock(ParticipantId blocker, ParticipantId blocked) implements WorldCommand {}

    /**
     * 20 Hz: flush accepted moves as one PositionsBatch per floor; every {@code audibleEveryTicks}-th tick also
     * recompute audible sets of floors that changed.
     */
    record Tick() implements WorldCommand {}

    /** Every few seconds: fix invariants (dead connections start the grace, expired graces leave). */
    record PeriodicCheck() implements WorldCommand {}
}
