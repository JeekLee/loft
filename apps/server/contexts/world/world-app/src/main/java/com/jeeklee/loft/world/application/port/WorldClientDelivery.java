package com.jeeklee.loft.world.application.port;

import com.jeeklee.loft.shared.exception.ErrorCode;
import java.util.function.BiConsumer;

/** Socket effects used by world admission; infrastructure owns framing and delivery queues. */
public interface WorldClientDelivery {
    void open(String connection, String user);

    void closed(String connection);

    enum Closure {
        UNAUTHENTICATED,
        SERVER_ERROR,
        OVERLOADED
    }

    void replace(String previous, String current);

    void close(String connection, Closure cause);

    void error(String connection, ErrorCode error);

    void rejected(String connection, ErrorCode error);

    void onJoinRefused(BiConsumer<String, String> handler);
}
