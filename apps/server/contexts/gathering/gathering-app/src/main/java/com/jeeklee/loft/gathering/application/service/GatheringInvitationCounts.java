package com.jeeklee.loft.gathering.application.service;

import com.jeeklee.loft.gathering.domain.model.gathering.CancelReason;
import com.jeeklee.loft.gathering.domain.model.gathering.StudioGathering;

import com.jeeklee.loft.gathering.application.port.GatheringInvitationRedactor;
import com.jeeklee.loft.gathering.application.repository.GatheringRepository;
import java.time.Clock;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

/** Finishes fan-out in a short transaction, also closing a concurrent TAKEDOWN race (M23 R29). */
@Service
public class GatheringInvitationCounts {
    private final GatheringRepository gatherings;
    private final GatheringInvitationRedactor redactor;
    private final Clock clock;

    public GatheringInvitationCounts(
            GatheringRepository gatherings,
            GatheringInvitationRedactor redactor,
            @org.springframework.beans.factory.annotation.Qualifier("gatheringClock") Clock clock) {
        this.gatherings = gatherings;
        this.redactor = redactor;
        this.clock = clock;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public StudioGathering record(StudioGathering created, int count) {
        var owner = created.ownerId();
        if (owner != null) gatherings.lock("owner:" + owner.value());
        gatherings.lock(created.venue().key());
        var current = gatherings.find(created.id().value()).orElseThrow();
        if (current.cancelReason() == CancelReason.TAKEDOWN)
            redactor.redact(current.id().value());
        return gatherings.save(current.withInvitedCount(count, clock.instant()));
    }
}
