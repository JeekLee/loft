package com.jeeklee.loft.studio.application.service;

import com.jeeklee.loft.studio.application.port.*;
import com.jeeklee.loft.studio.domain.model.event.StudioEvent;
import com.jeeklee.loft.studio.domain.model.event.StudioEventState;
import java.time.Clock;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

@Service
@RequiredArgsConstructor
public class StudioEventFanout {
    private final StudioEventQueries queries;
    private final StudioEventInvitationCounts counts;
    private final StudioEventFriends friends;
    private final StudioEventInvitationSender sender;

    @org.springframework.beans.factory.annotation.Qualifier("studioEventClock")
    private final Clock clock;

    @Value("${loft.features.messages:false}")
    private final boolean messages;

    @Value("${loft.features.studio-events:false}")
    private final boolean events;

    @Transactional(propagation = Propagation.NEVER)
    public StudioEvent deliver(StudioEvent created) {
        var owner = created.ownerId();
        if (!(messages && events) || owner == null || !owner.equals(created.createdBy()) || !created.notifyFriends())
            return created;
        // This read commits before any send. Never hold a gathering DB connection across recipient transactions.
        var current = queries.get(created.id().value());
        var state = current.state(clock.instant());
        if (state != StudioEventState.SCHEDULED && state != StudioEventState.LIVE) return current;
        int delivered;
        try {
            delivered = sender.send(
                    java.util.UUID.fromString(owner.value()),
                    current.id().value(),
                    current.title().value(),
                    friends.friendsOf(java.util.UUID.fromString(owner.value())));
        } catch (RuntimeException failure) {
            // Some recipient transactions may have committed before a later one failed. Still close a takedown race.
            try {
                counts.record(current, 0);
            } catch (RuntimeException cleanup) {
                failure.addSuppressed(cleanup);
            }
            throw failure;
        }
        return counts.record(current, delivered);
    }
}
