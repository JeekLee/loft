package com.jeeklee.loft.world.infrastructure.lifecycle;

import com.jeeklee.loft.world.infrastructure.listener.StudioEventRelay;
import lombok.RequiredArgsConstructor;
import org.springframework.context.SmartLifecycle;
import org.springframework.stereotype.Component;

/** Queue-position watermark: all prior changes precede the load, all later rereads follow it, before WS readiness. */
@Component
@RequiredArgsConstructor
public class WorldDirectoryBootstrap implements SmartLifecycle {
    private final StudioEventRelay studioEventRelay;
    private volatile boolean running;

    @Override
    public synchronized void start() {
        if (!running) {
            studioEventRelay.bootstrap();
            running = true;
        }
    }

    @Override
    public synchronized void stop() {
        running = false;
    }

    @Override
    public boolean isRunning() {
        return running;
    }

    @Override
    public int getPhase() {
        return SmartLifecycle.DEFAULT_PHASE - 4000;
    }
}
