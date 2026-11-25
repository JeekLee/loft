package com.jeeklee.loft.world.domain.model.presence;

import com.jeeklee.loft.shared.annotation.CheckReturnValue;
import lombok.NonNull;

/**
 * One live client connection (one WebSocket session) bound to a presence. Direct replies go to a connection,
 * broadcasts list the connections that receive them. The realtime adapter chooses the value.
 */
@CheckReturnValue
public record ConnectionId(@NonNull String value) {

    public ConnectionId {
        if (value.isBlank()) {
            throw new IllegalArgumentException("ConnectionId must not be blank");
        }
    }

    @Override
    public String toString() {
        return value;
    }
}
