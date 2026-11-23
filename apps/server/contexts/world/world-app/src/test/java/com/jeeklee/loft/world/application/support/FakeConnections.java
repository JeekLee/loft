package com.jeeklee.loft.world.application.support;

import com.jeeklee.loft.world.application.port.WorldConnections;
import com.jeeklee.loft.world.domain.model.presence.ConnectionId;
import java.util.HashSet;
import java.util.Set;

/** Every connection is open unless a test closes it. */
public final class FakeConnections implements WorldConnections {

    private final Set<ConnectionId> closed = new HashSet<>();

    public void close(ConnectionId connection) {
        closed.add(connection);
    }

    @Override
    public boolean isOpen(ConnectionId connection) {
        return !closed.contains(connection);
    }
}
