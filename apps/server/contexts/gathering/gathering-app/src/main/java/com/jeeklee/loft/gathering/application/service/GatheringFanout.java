package com.jeeklee.loft.gathering.application.service;

import com.jeeklee.loft.gathering.domain.model.gathering.GatheringState;
import com.jeeklee.loft.gathering.domain.model.gathering.StudioGathering;

import com.jeeklee.loft.gathering.application.port.*;
import java.time.Clock;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

@Service
public class GatheringFanout {
    private final GatheringQueries queries;
    private final GatheringInvitationCounts counts;
    private final GatheringFriends friends;
    private final GatheringInvitationSender sender;
    private final Clock clock;
    private final boolean enabled;

    public GatheringFanout(
            GatheringQueries queries,
            GatheringInvitationCounts counts,
            GatheringFriends friends,
            GatheringInvitationSender sender,
            @org.springframework.beans.factory.annotation.Qualifier("gatheringClock") Clock clock,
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
    public StudioGathering deliver(StudioGathering created) {
        var owner = created.ownerId();
        if (!enabled || owner == null || !owner.equals(created.createdBy()) || !created.notifyFriends()) return created;
        // This read commits before any send. Never hold a gathering DB connection across recipient transactions.
        var current = queries.get(created.id().value());
        var state = current.state(clock.instant());
        if (state != GatheringState.SCHEDULED && state != GatheringState.LIVE) return current;
        int delivered;
        try {
            delivered = sender.send(
                    owner.value(), current.id().value(), current.title().value(), friends.friendsOf(owner.value()));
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
