package com.jeeklee.loft.world.application.dto;

import com.jeeklee.loft.world.domain.model.common.ParticipantId;
import lombok.NonNull;

/**
 * A perform stage began or ended in the world (M22 FWS, ADR-0031): the one truth the friend perform alerts follow.
 * {@link Kind#BEGAN} only when the world accepted the begin (performer in the room, a booth on the map);
 * {@link Kind#ENDED} for every way the world drops a stage: playback's end, the performer leaving the room or being
 * removed, a new item, a relayout without a booth. Emitted once per transition, after the command, on the actor thread.
 */
public record StageChange(
        @NonNull Kind kind,
        @NonNull String studioId,
        @NonNull String itemId,
        @NonNull ParticipantId performer) {
    public enum Kind {
        BEGAN,
        ENDED
    }
}
