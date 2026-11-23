package com.jeeklee.loft.world.application.port;

import com.jeeklee.loft.world.domain.model.presence.ConnectionId;

/**
 * Which connections are really alive, read by the periodic check (correctness comes from live sockets, not from
 * client signals). Must be a cheap, thread-safe, non-blocking lookup.
 */
public interface WorldConnections {

    boolean isOpen(ConnectionId connection);
}
