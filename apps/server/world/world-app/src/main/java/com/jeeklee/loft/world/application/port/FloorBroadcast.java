package com.jeeklee.loft.world.application.port;

import com.jeeklee.loft.world.domain.event.FloorEvent;
import com.jeeklee.loft.world.domain.model.ConnectionId;
import com.jeeklee.loft.world.domain.model.FloorId;
import java.util.List;

/**
 * One floor-scoped broadcast: {@code seq} is the floor's next seq (>= 1) and {@code recipients} every connection
 * joined to the floor at that moment, the sender included (no floor seq is skipped for anyone on the floor).
 */
public record FloorBroadcast(FloorId floor, long seq, FloorEvent event, List<ConnectionId> recipients) {

    public FloorBroadcast {
        if (seq < 1) {
            throw new IllegalArgumentException("Broadcast seq starts at 1");
        }
        recipients = List.copyOf(recipients);
    }
}
