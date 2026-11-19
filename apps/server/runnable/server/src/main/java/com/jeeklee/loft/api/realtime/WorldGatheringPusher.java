package com.jeeklee.loft.api.realtime;

import com.jeeklee.loft.api.config.FeatureProperties;
import com.jeeklee.loft.gathering.application.port.GatheringPusher;
import com.jeeklee.loft.protocol.v1.GatheringsChanged;
import com.jeeklee.loft.protocol.v1.ServerMessage;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** After-commit hints, coalesced like FloorsChanged, through every socket's nonblocking outbound queue. */
@Component
public class WorldGatheringPusher implements GatheringPusher {
    private final WorldRuntime world;
    private final boolean enabled;
    private final Clock clock;
    private boolean dirty;
    private long revision;
    private Instant last = Instant.MIN;

    public WorldGatheringPusher(WorldRuntime world, FeatureProperties features, Clock clock) {
        this.world = world;
        this.enabled = features.studioEvents();
        this.clock = clock;
    }

    @Override
    public synchronized void changed() {
        if (enabled) dirty = true;
    }

    @Scheduled(fixedDelay = 1000)
    public synchronized void flush() {
        var now = clock.instant();
        if (!enabled || !dirty || now.isBefore(last.plus(Duration.ofSeconds(1)))) return;
        world.outbound()
                .toAll(ServerMessage.newBuilder()
                        .setGatheringsChanged(GatheringsChanged.newBuilder().setRevision(++revision))
                        .build());
        last = now;
        dirty = false;
    }
}
