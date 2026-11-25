package com.jeeklee.loft.studio.application.service;

import com.jeeklee.loft.studio.application.port.StudioEventInvitationRedactor;
import com.jeeklee.loft.studio.application.repository.StudioEventRepository;
import com.jeeklee.loft.studio.domain.model.event.CancelReason;
import com.jeeklee.loft.studio.domain.model.event.StudioEvent;
import java.time.Clock;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

/** Finishes fan-out in a short transaction, also closing a concurrent TAKEDOWN race (M23 R29). */
@Service
@RequiredArgsConstructor
public class StudioEventInvitationCounts {
    private final StudioEventRepository studioEventRepository;
    private final StudioEventInvitationRedactor studioEventInvitationRedactor;

    @org.springframework.beans.factory.annotation.Qualifier("studioEventClock")
    private final Clock clock;

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public StudioEvent record(StudioEvent created, int count) {
        var owner = created.ownerId();
        if (owner != null) studioEventRepository.lock("owner:" + owner.value());
        studioEventRepository.lock(created.venue().key());
        var current = studioEventRepository.find(created.id().value()).orElseThrow();
        if (current.cancelReason() == CancelReason.TAKEDOWN)
            studioEventInvitationRedactor.redact(current.id().value());
        return studioEventRepository.save(current.withInvitedCount(count, clock.instant()));
    }
}
