package com.jeeklee.loft.world.application.port;

import com.jeeklee.loft.world.domain.model.common.ParticipantId;
import java.util.Objects;

/**
 * A perform stage began or ended in the world (M22 FWS, ADR-0031): the one truth the friend perform alerts follow.
 * {@link Kind#BEGAN} only when the world accepted the begin (performer in the room, a booth on the map);
 * {@link Kind#ENDED} for every way the world drops a stage: playback's end, the performer leaving the room or being
 * removed, a new item, a relayout without a booth. Emitted once per transition, after the command, on the actor thread.
 */
public record StageChange(Kind kind, String studioId, String itemId, ParticipantId performer) {
    public enum Kind {
        BEGAN,
        ENDED
    }

    public StageChange {
        Objects.requireNonNull(kind);
        Objects.requireNonNull(studioId);
        Objects.requireNonNull(itemId);
        Objects.requireNonNull(performer);
    }
}
