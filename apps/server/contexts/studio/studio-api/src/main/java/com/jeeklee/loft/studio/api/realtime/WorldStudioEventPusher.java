package com.jeeklee.loft.studio.api.realtime;

import com.jeeklee.loft.protocol.v1.GatheringsChanged;
import com.jeeklee.loft.protocol.v1.ServerMessage;
import com.jeeklee.loft.studio.application.port.StudioGatheringPushes;
import com.jeeklee.loft.studio.application.port.StudioPushDelivery;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** After-commit hints, coalesced like FloorsChanged, through every socket's nonblocking outbound queue. */
@Component
@RequiredArgsConstructor
public class WorldStudioEventPusher implements StudioGatheringPushes {
    private final StudioPushDelivery studioPushDelivery;
    private final Clock clock;
    private boolean dirty;
    private long revision;
    private Instant last = Instant.MIN;

    @Override
    public synchronized void changed() {
        dirty = true;
    }

    @Override
    public synchronized void flush() {
        var now = clock.instant();
        if (!dirty || now.isBefore(last.plus(Duration.ofSeconds(1)))) return;
        studioPushDelivery.toAll(ServerMessage.newBuilder()
                .setGatheringsChanged(GatheringsChanged.newBuilder().setRevision(++revision))
                .build()
                .toByteArray());
        last = now;
        dirty = false;
    }
}
