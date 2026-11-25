package com.jeeklee.loft.api.realtime;

import com.jeeklee.loft.protocol.v1.ServerMessage;
import com.jeeklee.loft.studio.application.event.StudioAnnouncementsChanged;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/** Committed REST invalidations, deduplicated into at most one world-wide direct batch per second. */
@Component
@RequiredArgsConstructor
public class WorldAnnouncementPusher {
    private final WorldRuntime worldRuntime;
    private final Clock clock;
    private final Set<String> strings = new LinkedHashSet<>();
    private Instant last = Instant.MIN;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public synchronized void changed(StudioAnnouncementsChanged event) {
        strings.add(event.studioId().value());
    }

    @Scheduled(fixedDelay = 1000)
    public synchronized void flush() {
        if (strings.isEmpty()) return;
        var now = clock.instant();
        if (now.isBefore(last.plus(Duration.ofSeconds(1)))) return;
        var ids = List.copyOf(strings);
        // Reserve the window and clear only this batch before delivery: a reentrant change survives.
        strings.clear();
        last = now;
        worldRuntime
                .outbound()
                .toAll(ServerMessage.newBuilder()
                        .setStudioAnnouncementsChanged(
                                com.jeeklee.loft.protocol.v1.StudioAnnouncementsChanged.newBuilder()
                                        .addAllStudioIds(ids))
                        .build());
    }
}
