package com.jeeklee.loft.world.application.port;

import com.jeeklee.loft.world.domain.model.common.ParticipantId;

/** World-owned inbound port. Implementations only enqueue; no waits, I/O or playback calls. */
public interface PerformStage {
    void begin(String studioId, String itemId, ParticipantId performer);

    void end(String studioId, String itemId);
}
