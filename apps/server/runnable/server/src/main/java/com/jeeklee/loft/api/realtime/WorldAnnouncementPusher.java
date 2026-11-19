package com.jeeklee.loft.api.realtime;

import com.jeeklee.loft.api.config.FeatureProperties;
import com.jeeklee.loft.protocol.v1.ServerMessage;
import com.jeeklee.loft.studio.application.event.StudioAnnouncementsChanged;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/** REST invalidation only: direct hints never alter floor/room sequences or their snapshots. */
@Component
public class WorldAnnouncementPusher {
    private final WorldRuntime world;
    private final boolean enabled;

    public WorldAnnouncementPusher(WorldRuntime world, FeatureProperties features) {
        this.world = world;
        this.enabled = features.studioEvents();
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void changed(StudioAnnouncementsChanged event) {
        if (!enabled) return;
        world.outbound()
                .toAll(ServerMessage.newBuilder()
                        .setStudioAnnouncementsChanged(
                                com.jeeklee.loft.protocol.v1.StudioAnnouncementsChanged.newBuilder()
                                        .setStudioId(event.studioId().value()))
                        .build());
    }
}
