package com.jeeklee.loft.world.application.port;

import com.jeeklee.loft.world.application.dto.WorldStage;
import java.util.function.*;

/** Temporary encoded-frame bridge for adapters awaiting their own realtime extraction. FIFO stays in world infra. */
public interface WorldWireDelivery {
    void direct(String connection, byte[] frame);

    int toUser(String user, byte[] frame);

    void toAll(byte[] frame);

    void onBaseline(BiConsumer<String, String> handler);

    void onStage(Consumer<WorldStage> handler);
}
