package com.jeeklee.loft.shared.support.realtime;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import org.springframework.stereotype.Component;

/** Common connection ownership; the registered outlet retains its existing bounded FIFO. */
@Component
@lombok.RequiredArgsConstructor
public class RealtimeOutboundRegistry implements RealtimeOutbound {
    private record Outlet(String user, Consumer<byte[]> enqueue) {}

    private final Map<String, Outlet> outlets = new ConcurrentHashMap<>();

    public void register(String connection, String user, Consumer<byte[]> enqueue) {
        outlets.put(connection, new Outlet(user, enqueue));
    }

    public void remove(String connection) {
        outlets.remove(connection);
    }

    @Override
    public void toAll(byte[] frame) {
        for (var outlet : outlets.values()) outlet.enqueue().accept(frame);
    }

    @Override
    public int toUser(String user, byte[] frame) {
        int count = 0;
        for (var outlet : outlets.values())
            if (outlet.user().equals(user)) {
                outlet.enqueue().accept(frame);
                count++;
            }
        return count;
    }
}
