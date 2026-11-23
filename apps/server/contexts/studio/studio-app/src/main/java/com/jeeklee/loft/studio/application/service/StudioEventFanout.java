package com.jeeklee.loft.studio.application.service;

import com.jeeklee.loft.studio.application.port.*;
import com.jeeklee.loft.studio.domain.model.event.StudioEvent;
import com.jeeklee.loft.studio.domain.model.event.StudioEventState;
import java.time.Clock;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

@Service
public class StudioEventFanout {
    private final StudioEventQueries queries;
    private final StudioEventInvitationCounts counts;
    private final StudioEventFriends friends;
    private final StudioEventInvitationSender sender;
    private final Clock clock;
    private final boolean enabled;

    public StudioEventFanout(
            StudioEventQueries queries,
            StudioEventInvitationCounts counts,
            StudioEventFriends friends,
            StudioEventInvitationSender sender,
            @org.springframework.beans.factory.annotation.Qualifier("studioEventClock") Clock clock,
            @Value("${loft.features.messages:false}") boolean messages,
            @Value("${loft.features.studio-events:false}") boolean events) {
        this.queries = queries;
        this.counts = counts;
        this.friends = friends;
        this.sender = sender;
        this.clock = clock;
        enabled = messages && events;
    }

    @Transactional(propagation = Propagation.NEVER)
    public StudioEvent deliver(StudioEvent created) {
        var owner = created.ownerId();
        if (!enabled || owner == null || !owner.equals(created.createdBy()) || !created.notifyFriends()) return created;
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
