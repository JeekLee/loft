package com.jeeklee.loft.world.domain.event;

import com.jeeklee.loft.world.domain.model.common.ParticipantId;
import com.jeeklee.loft.world.domain.model.presence.ChatText;
import com.jeeklee.loft.world.domain.model.presence.EmoteKind;
import com.jeeklee.loft.world.domain.model.presence.LeaveReason;
import com.jeeklee.loft.world.domain.model.presence.PositionUpdate;
import com.jeeklee.loft.world.domain.model.presence.Presence;
import com.jeeklee.loft.world.domain.model.presence.Profile;
import com.jeeklee.loft.world.domain.model.studio.StudioInfo;
import com.jeeklee.loft.world.domain.model.studio.StudioSlot;
import java.time.Instant;
import java.util.List;
import lombok.NonNull;
import org.jspecify.annotations.Nullable;

/**
 * A floor-scoped broadcast event; inside a studio the same events are room-scoped (M4). Each state change gets the next seq of its floor; one state transition is one
 * event. Speech bubbles and emotes are events only: they are never part of the floor state or a snapshot, and they
 * are not {@link #sequenced()} (Ruling R3: they go out with seq 0 so skipping a blocked recipient leaves no gap).
 */
public sealed interface FloorEvent {

    /** Whether the event takes the floor's next seq; false for bubbles and emotes. */
    default boolean sequenced() {
        return true;
    }

    /** Positions accepted since the previous tick, one entry per person who moved. */
    record PositionsBatch(@NonNull List<PositionUpdate> positions) implements FloorEvent {
        public PositionsBatch {
            positions = List.copyOf(positions);
        }
    }

    /** Someone appeared on the floor (joined, came by elevator, or came back after the grace expired). */
    record PresenceJoined(@NonNull Presence presence) implements FloorEvent {}

    /** Someone left the floor. */
    record PresenceLeft(
            @NonNull ParticipantId userId, @NonNull LeaveReason reason) implements FloorEvent {}

    /** Someone's name, tag or look changed (full replacement). */
    record PresenceUpdated(
            @NonNull ParticipantId userId, @NonNull Profile profile, boolean away) implements FloorEvent {
        public PresenceUpdated(ParticipantId userId, Profile profile) {
            this(userId, profile, false);
        }
    }

    /** A speech bubble; {@code sentAt} is when the server accepted it. */
    record ChatBubble(
            @NonNull ParticipantId userId,
            @NonNull ChatText text,
            @NonNull Instant sentAt) implements FloorEvent {
        @Override
        public boolean sequenced() {
            return false;
        }
    }

    /** Someone showed an emote. */
    record EmoteShown(
            @NonNull ParticipantId userId, @NonNull EmoteKind kind) implements FloorEvent {
        @Override
        public boolean sequenced() {
            return false;
        }
    }

    /** Someone sat down ({@code seatId}) or stood up ({@code null}). */
    record SitState(@NonNull ParticipantId userId, @Nullable String seatId) implements FloorEvent {}

    /** A studio door on the floor changed state, name or head count (floor scope only). */
    record SlotUpdated(@NonNull StudioSlot slot) implements FloorEvent {}

    record StudioNeonChanged(@NonNull com.jeeklee.loft.world.domain.model.studio.StudioNeon neon)
            implements FloorEvent {}

    /** The studio's name or lock changed (room scope only). */
    record StudioUpdated(@NonNull StudioInfo studio) implements FloorEvent {}
}
