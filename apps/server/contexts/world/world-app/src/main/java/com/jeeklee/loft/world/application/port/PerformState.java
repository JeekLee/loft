package com.jeeklee.loft.world.application.port;

import com.jeeklee.loft.world.domain.model.common.ParticipantId;
import com.jeeklee.loft.world.domain.model.presence.ConnectionId;
import java.util.List;
import java.util.Set;

/** Direct room stage state, with explicit recipients captured by the actor. Empty itemId means no stage. */
public record PerformState(
        String studioId,
        long version,
        String itemId,
        String performerUserId,
        boolean talkbackEnabled,
        Set<ParticipantId> talkbackUserIds,
        boolean performerConnected,
        List<ConnectionId> recipients) {
    public PerformState {
        talkbackUserIds = Set.copyOf(talkbackUserIds);
        recipients = List.copyOf(recipients);
    }
}
