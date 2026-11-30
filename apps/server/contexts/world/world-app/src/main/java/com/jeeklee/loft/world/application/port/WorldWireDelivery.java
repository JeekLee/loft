package com.jeeklee.loft.world.application.port;

import com.jeeklee.loft.world.application.dto.WorldStage;
import java.util.function.*;

/** Temporary encoded-frame bridge for adapters awaiting their own realtime extraction. FIFO stays in world infra. */
public interface WorldWireDelivery {
    record Fence(
            long generation,
            long epoch,
            @org.jspecify.annotations.Nullable String scope) {}

    @org.jspecify.annotations.Nullable
    Fence fence(String connection);

    void direct(String connection, Fence fence, byte[] frame);

    void direct(String connection, byte[] frame);

    int toUser(String user, byte[] frame);

    void toAll(byte[] frame);

    void onBaseline(BiConsumer<String, String> handler);

    void onStage(Consumer<WorldStage> handler);
}
