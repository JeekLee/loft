package com.jeeklee.loft.world.application.dto;

import com.jeeklee.loft.world.domain.model.common.ParticipantId;
import com.jeeklee.loft.world.domain.model.presence.ConnectionId;
import java.util.List;
import java.util.Set;
import lombok.NonNull;

/** Direct room stage state, with explicit recipients captured by the actor. Empty itemId means no stage. */
public record PerformState(
        @NonNull String studioId,
        long version,
        @NonNull String itemId,
        @NonNull String performerUserId,
        boolean talkbackEnabled,
        @NonNull Set<ParticipantId> talkbackUserIds,
        boolean performerConnected,
        @NonNull List<ConnectionId> recipients) {
    public PerformState {
        talkbackUserIds = Set.copyOf(talkbackUserIds);
        recipients = List.copyOf(recipients);
    }
}
