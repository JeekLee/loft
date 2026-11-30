package com.jeeklee.loft.studio.api.realtime;

import com.jeeklee.loft.protocol.v1.ServerMessage;
import com.jeeklee.loft.studio.application.port.StudioAnnouncementPushes;
import com.jeeklee.loft.studio.application.port.StudioPushDelivery;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Committed REST invalidations, deduplicated into at most one world-wide direct batch per second. */
@Component
@RequiredArgsConstructor
public class WorldAnnouncementPusher implements StudioAnnouncementPushes {
    private final StudioPushDelivery studioPushDelivery;
    private final Clock clock;
    private final Set<String> dirty = new LinkedHashSet<>();
    private Instant last = Instant.MIN;

    @Override
    public synchronized void changed(String studioId) {
        dirty.add(studioId);
    }

    @Override
    public synchronized void flush() {
        if (dirty.isEmpty()) return;
        var now = clock.instant();
        if (now.isBefore(last.plus(Duration.ofSeconds(1)))) return;
        var ids = List.copyOf(dirty);
        // Reserve the window and clear only this batch before delivery: a reentrant change survives.
        dirty.clear();
        last = now;
        studioPushDelivery.toAll(ServerMessage.newBuilder()
                .setStudioAnnouncementsChanged(com.jeeklee.loft.protocol.v1.StudioAnnouncementsChanged.newBuilder()
                        .addAllStudioIds(ids))
                .build()
                .toByteArray());
    }
}
