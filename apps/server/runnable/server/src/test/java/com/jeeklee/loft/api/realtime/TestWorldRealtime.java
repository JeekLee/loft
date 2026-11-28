package com.jeeklee.loft.api.realtime;

import com.jeeklee.loft.world.application.service.WorldFacade;
import com.jeeklee.loft.world.infrastructure.external.realtime.WorldDelivery;

final class TestWorldRealtime extends WorldRealtime {
    private final com.jeeklee.loft.world.infrastructure.runtime.WorldRuntime host;
    private final java.util.concurrent.ExecutorService io;

    TestWorldRealtime(
            WorldFacade facade,
            WorldDelivery delivery,
            com.jeeklee.loft.world.infrastructure.runtime.WorldRuntime host,
            java.util.concurrent.ExecutorService io) {
        super(facade, delivery);
        this.host = host;
        this.io = io;
    }

    public void start() {
        host.start();
    }

    public void stop() {
        host.stop();
        io.shutdownNow();
    }

    public int queuedCommands() {
        return host.queuedCommands();
    }
}
