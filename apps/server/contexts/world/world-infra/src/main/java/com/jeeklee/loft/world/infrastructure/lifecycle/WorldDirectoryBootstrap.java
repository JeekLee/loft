package com.jeeklee.loft.world.infrastructure.lifecycle;

import com.jeeklee.loft.world.application.port.StudioDirectory;
import com.jeeklee.loft.world.application.port.StudioFeed;
import com.jeeklee.loft.world.domain.model.floor.FloorId;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.SmartLifecycle;
import org.springframework.stereotype.Component;

/** Full load on the lifecycle caller, concurrent with relay deltas and their retry deadlines, as on base. */
@Slf4j
@Component
@RequiredArgsConstructor
public class WorldDirectoryBootstrap implements SmartLifecycle {
    private final StudioDirectory studioDirectory;
    private final StudioFeed studioFeed;
    private volatile boolean running;

    @Override
    public synchronized void start() {
        if (!running) {
            studioFeed.beginBootstrap();
            StudioDirectory.Loaded loaded = studioDirectory.load();
            studioFeed.completeBootstrap(loaded);
            log.info(
                    "Studio directory loaded: floors {}, {} studio(s)",
                    loaded.floors().stream().map(FloorId::value).toList(),
                    loaded.studios().size());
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
