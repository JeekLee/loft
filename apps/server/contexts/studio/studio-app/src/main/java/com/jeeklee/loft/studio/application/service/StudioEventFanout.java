package com.jeeklee.loft.studio.application.service;

import com.jeeklee.loft.studio.application.port.*;
import com.jeeklee.loft.studio.domain.model.event.StudioEvent;
import com.jeeklee.loft.studio.domain.model.event.StudioEventState;
import java.time.Clock;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

@Service
@RequiredArgsConstructor
public class StudioEventFanout {
    private final StudioEventQueries studioEventQueries;
    private final StudioEventInvitationCounts studioEventInvitationCounts;
    private final StudioEventFriends studioEventFriends;
    private final StudioEventInvitationSender studioEventInvitationSender;

    @org.springframework.beans.factory.annotation.Qualifier("studioEventClock")
    private final Clock clock;

    @Transactional(propagation = Propagation.NEVER)
    public StudioEvent deliver(StudioEvent created) {
        var owner = created.ownerId();
        if (owner == null || !owner.equals(created.createdBy()) || !created.notifyFriends()) return created;
        // This read commits before any send. Never hold a gathering DB connection across recipient transactions.
        var current = studioEventQueries.get(created.id().value());
        var state = current.state(clock.instant());
        if (state != StudioEventState.SCHEDULED && state != StudioEventState.LIVE) return current;
        int delivered;
        try {
            delivered = studioEventInvitationSender.send(
                    java.util.UUID.fromString(owner.value()),
                    current.id().value(),
                    current.title().value(),
                    studioEventFriends.friendsOf(java.util.UUID.fromString(owner.value())));
        } catch (RuntimeException failure) {
            // Some recipient transactions may have committed before a later one failed. Still close a takedown race.
            try {
                studioEventInvitationCounts.record(current, 0);
            } catch (RuntimeException cleanup) {
                failure.addSuppressed(cleanup);
            }
            throw failure;
        }
        return studioEventInvitationCounts.record(current, delivered);
    }
}
