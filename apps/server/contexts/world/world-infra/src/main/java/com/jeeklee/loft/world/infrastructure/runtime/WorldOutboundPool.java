package com.jeeklee.loft.world.infrastructure.runtime;

import com.jeeklee.loft.world.application.port.WorldDeliveryExecutor;
import java.util.concurrent.ExecutorService;

/** Keeps the world platform pool out of Boot's global Executor-bean selection. */
public final class WorldOutboundPool implements WorldDeliveryExecutor, AutoCloseable {
    private final ExecutorService executor = WorldRuntime.outboundExecutor();

    @Override
    public void execute(Runnable action) {
        executor.execute(action);
    }

    public ExecutorService executor() {
        return executor;
    }

    @Override
    public void close() {
        executor.shutdownNow();
    }
}
