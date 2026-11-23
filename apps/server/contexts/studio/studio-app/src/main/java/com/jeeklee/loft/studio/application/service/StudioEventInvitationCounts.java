package com.jeeklee.loft.studio.application.service;

import com.jeeklee.loft.studio.application.port.StudioEventInvitationRedactor;
import com.jeeklee.loft.studio.application.repository.StudioEventRepository;
import com.jeeklee.loft.studio.domain.model.event.CancelReason;
import com.jeeklee.loft.studio.domain.model.event.StudioEvent;
import java.time.Clock;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

/** Finishes fan-out in a short transaction, also closing a concurrent TAKEDOWN race (M23 R29). */
@Service
public class StudioEventInvitationCounts {
    private final StudioEventRepository gatherings;
    private final StudioEventInvitationRedactor redactor;
    private final Clock clock;

    public StudioEventInvitationCounts(
            StudioEventRepository gatherings,
            StudioEventInvitationRedactor redactor,
            @org.springframework.beans.factory.annotation.Qualifier("studioEventClock") Clock clock) {
        this.gatherings = gatherings;
        this.redactor = redactor;
        this.clock = clock;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public StudioEvent record(StudioEvent created, int count) {
        var owner = created.ownerId();
        if (owner != null) gatherings.lock("owner:" + owner.value());
        gatherings.lock(created.venue().key());
        var current = gatherings.find(created.id().value()).orElseThrow();
        if (current.cancelReason() == CancelReason.TAKEDOWN)
            redactor.redact(current.id().value());
        return gatherings.save(current.withInvitedCount(count, clock.instant()));
    }
}
