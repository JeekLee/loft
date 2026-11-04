package com.jeeklee.loft.world.domain.event;

import com.jeeklee.loft.world.domain.model.ChatText;
import com.jeeklee.loft.world.domain.model.EmoteKind;
import com.jeeklee.loft.world.domain.model.LeaveReason;
import com.jeeklee.loft.world.domain.model.ParticipantId;
import com.jeeklee.loft.world.domain.model.PositionUpdate;
import com.jeeklee.loft.world.domain.model.Presence;
import com.jeeklee.loft.world.domain.model.Profile;
import java.time.Instant;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * A floor-scoped broadcast event. Each one gets the next seq of its floor; one state transition is one event.
 * Speech bubbles and emotes are events only: they are never part of the floor state or a snapshot.
 */
public sealed interface FloorEvent {

    /** Positions accepted since the previous tick, one entry per person who moved. */
    record PositionsBatch(List<PositionUpdate> positions) implements FloorEvent {
        public PositionsBatch {
            positions = List.copyOf(positions);
        }
    }

    /** Someone appeared on the floor (joined, came by elevator, or came back after the grace expired). */
    record PresenceJoined(Presence presence) implements FloorEvent {}

    /** Someone left the floor. */
    record PresenceLeft(ParticipantId userId, LeaveReason reason) implements FloorEvent {}

    /** Someone's name, tag or look changed (full replacement). */
    record PresenceUpdated(ParticipantId userId, Profile profile) implements FloorEvent {}

    /** A speech bubble; {@code sentAt} is when the server accepted it. */
    record ChatBubble(ParticipantId userId, ChatText text, Instant sentAt) implements FloorEvent {}

    /** Someone showed an emote. */
    record EmoteShown(ParticipantId userId, EmoteKind kind) implements FloorEvent {}

    /** Someone sat down ({@code seatId}) or stood up ({@code null}). */
    record SitState(ParticipantId userId, @Nullable String seatId) implements FloorEvent {}
}
