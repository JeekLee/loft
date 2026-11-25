package com.jeeklee.loft.world.application.port;

import com.jeeklee.loft.world.domain.model.common.ParticipantId;

/** World-owned inbound port. Implementations only enqueue; no waits, I/O or playback calls. */
public interface PerformStage {
    void begin(String studioId, String itemId, ParticipantId performer);

    void end(String studioId, String itemId);

    default void beginFor(String studioId, String itemId, String performer) {
        begin(studioId, itemId, new ParticipantId(performer));
    }
}
