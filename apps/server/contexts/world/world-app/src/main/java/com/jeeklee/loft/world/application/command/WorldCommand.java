package com.jeeklee.loft.world.application.command;

import com.jeeklee.loft.world.application.port.Whereabouts;
import com.jeeklee.loft.world.domain.model.common.Facing;
import com.jeeklee.loft.world.domain.model.common.ParticipantId;
import com.jeeklee.loft.world.domain.model.common.WorldPoint;
import com.jeeklee.loft.world.domain.model.floor.FloorId;
import com.jeeklee.loft.world.domain.model.presence.ConnectionId;
import com.jeeklee.loft.world.domain.model.presence.EmoteKind;
import com.jeeklee.loft.world.domain.model.presence.Profile;
import com.jeeklee.loft.world.domain.model.studio.StudioEntry;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import org.jspecify.annotations.Nullable;

/**
 * Everything the world actor does starts as one of these, processed one at a time on the actor's mailbox. Client
 * commands name the user and the connection they came from; a command from a connection that is not the user's
 * current one is refused with {@code WLD-002}.
 */
public sealed interface WorldCommand {
    /** Captures that an entry attempt began outside a room, before off-actor admission starts. */
    record PrepareStudioEntry(ParticipantId userId, ConnectionId connection, CompletableFuture<Boolean> ready)
            implements WorldCommand {}

    record KickFromStudio(ParticipantId userId, ConnectionId connection, ParticipantId target, int banMinutes)
            implements WorldCommand {}

    record KickPersisted(KickFromStudio request, String studioId, long attempt, long banUntilMs, boolean success)
            implements WorldCommand {}

    /**
     * Enter the world, or reconnect (resume within the grace), or re-ask for the snapshot. {@code blocked} is everyone
     * the joiner blocked, read by the adapter for this join (Ruling R4): applied in the same command, before the member
     * is created or re-attached, so nothing between "blocks set" and "joined" (a grace expiry) can erase them (review
     * V5 I1). A refused join keeps none. Null keeps what the actor holds (tests, re-sent joins).
     */
    record Join(
            ParticipantId userId,
            Profile profile,
            ConnectionId connection,
            @Nullable Set<ParticipantId> blocked) implements WorldCommand {
        public Join {
            blocked = blocked == null ? null : Set.copyOf(blocked);
        }

        /** A join that keeps the blocks the actor holds. */
        public Join(ParticipantId userId, Profile profile, ConnectionId connection) {
            this(userId, profile, connection, null);
        }
    }

    /** Visibility changes the current connected presence without disconnecting it. */
    record SetAway(ParticipantId userId, ConnectionId connection, boolean away) implements WorldCommand {}

    /** Intentional exit keeps a short silent grace; revoked logins leave immediately. */
    record Disconnect(ParticipantId userId, ConnectionId connection, boolean leaving, boolean revoked)
            implements WorldCommand {
        public Disconnect(ParticipantId userId, ConnectionId connection, boolean leaving) {
            this(userId, connection, leaving, false);
        }

        public Disconnect(ParticipantId userId, ConnectionId connection) {
            this(userId, connection, false);
        }
    }

    /** Remove the presence now (account deleted or explicit removal): PresenceLeft(REMOVED). */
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
     * Everyone {@code userId} has blocked (Ruling R4), replacing what the actor held for them: a re-read after a Join
     * whose read raced a block event. Ignored for someone not in the world (their next {@link Join} carries their
     * blocks); dropped when the user leaves. Blocks are mutual for hearing and bubbles (R8): a pair is blocked when
     * either side blocked.
     */
    record SetBlocks(ParticipantId userId, Set<ParticipantId> blocked) implements WorldCommand {
        public SetBlocks {
            blocked = Set.copyOf(blocked);
        }
    }

    /**
     * {@code blocker} blocked {@code blocked} (moderation, after commit). Idempotent. Ignored while the blocker is not in
     * the world: their next {@link Join} reads it.
     */
    record AddBlock(ParticipantId blocker, ParticipantId blocked) implements WorldCommand {}

    /** {@code blocker} unblocked {@code blocked} (moderation, after commit). Idempotent. */
    record RemoveBlock(ParticipantId blocker, ParticipantId blocked) implements WorldCommand {}

    /**
     * A read (M3 V5, the context of a report): where each of {@code participants} is, completed on the actor thread
     * by this command; whoever is not in the world is missing from the map. The asker waits with a timeout on its own
     * thread and must not chain non-async stages onto {@code answer} (they would run on the actor thread).
     */
    record Locate(Set<ParticipantId> participants, CompletableFuture<Map<ParticipantId, Whereabouts>> answer)
            implements WorldCommand {
        public Locate {
            participants = Set.copyOf(participants);
        }
    }

    // --- studios (M4): the directory comes from the studio BC (world-infra adapter), entry from the client.

    /**
     * The whole studio directory and the allocated floors (startup, or a re-sync): floors are added, never removed;
     * studios missing from {@code studios} are closed (everyone inside moved out), the others are added or updated.
     */
    record LoadDirectory(List<StudioEntry> studios, List<FloorId> floors) implements WorldCommand {
        public LoadDirectory {
            studios = List.copyOf(studios);
            floors = List.copyOf(floors);
        }
    }

    /** A studio was allocated, renamed, locked or unlocked. A studio taking an occupied slot closes the old one. */
    record StudioChanged(StudioEntry studio) implements WorldCommand {}

    /** A studio was revoked or returned: everyone inside comes out at its door ({@code CLOSED}), the slot empties. */
    record StudioClosed(String studioId) implements WorldCommand {}

    /** A floor was added to the building (floor template). Idempotent. */
    record FloorAdded(FloorId floor) implements WorldCommand {}

    /** Enter studio {@code studioId} through its door; {@code grant} is the password check done outside the actor. */
    record EnterStudio(ParticipantId userId, ConnectionId connection, String studioId, EntryGrant grant)
            implements WorldCommand {}

    /** Visit a studio from any floor or room; the adapter resolves the destination and obtains the grant outside the actor. */
    record VisitStudio(ParticipantId userId, ConnectionId connection, String studioId, EntryGrant grant)
            implements WorldCommand {}

    /** Leave the current studio through its exit door. */
    record LeaveStudio(ParticipantId userId, ConnectionId connection) implements WorldCommand {}

    record BeginStage(String studioId, String itemId, ParticipantId performer) implements WorldCommand {}

    record SetStudioSign(String studioId, com.jeeklee.loft.world.domain.model.studio.NeonSign sign)
            implements WorldCommand {}

    record EndStage(String studioId, String itemId) implements WorldCommand {}

    record TalkbackHold(ParticipantId userId, ConnectionId connection, boolean holding) implements WorldCommand {}

    record SetTalkbackEnabled(ParticipantId userId, ConnectionId connection, boolean enabled) implements WorldCommand {}

    /**
     * 20 Hz: flush accepted moves as one PositionsBatch per floor; every {@code audibleEveryTicks}-th tick also
     * recompute audible sets of floors that changed.
     */
    record Tick() implements WorldCommand {}

    /** Every few seconds: fix invariants (dead connections start the grace, expired graces leave). */
    record PeriodicCheck() implements WorldCommand {}
}
