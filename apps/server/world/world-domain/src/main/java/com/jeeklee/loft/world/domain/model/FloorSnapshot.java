package com.jeeklee.loft.world.domain.model;

import com.jeeklee.loft.shared.annotation.CheckReturnValue;
import java.util.List;

/**
 * Full state of one floor for one receiver. {@code seq} is the floor's broadcast seq when it was taken: the
 * receiver applies only floor events with a greater seq. Never contains speech bubbles or emotes.
 */
@CheckReturnValue
public record FloorSnapshot(long seq, ParticipantId self, FloorInfo floor, List<Presence> presences) {

    public FloorSnapshot {
        presences = List.copyOf(presences);
    }
}
