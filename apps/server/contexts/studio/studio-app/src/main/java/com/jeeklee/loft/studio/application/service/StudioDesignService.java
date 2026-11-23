package com.jeeklee.loft.studio.application.service;

import com.jeeklee.loft.studio.domain.model.common.MemberId;
import com.jeeklee.loft.studio.domain.model.studio.Studio;
import com.jeeklee.loft.studio.domain.model.studio.StudioDesign;
import com.jeeklee.loft.studio.domain.model.studio.StudioId;

import com.jeeklee.loft.shared.exception.CommonErrorCode;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import com.jeeklee.loft.studio.application.event.StudioDesignChanged;
import com.jeeklee.loft.studio.application.repository.StudioRepository;
import com.jeeklee.loft.studio.domain.exception.StudioErrorCode;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class StudioDesignService {
    private final StudioRepository studios;
    private final ApplicationEventPublisher events;
    private final Clock clock;
    private final TransactionTemplate transaction;
    private final Map<StudioId, Instant> changedAt = new HashMap<>();

    public StudioDesignService(
            StudioRepository studios,
            ApplicationEventPublisher events,
            Clock clock,
            PlatformTransactionManager transactions) {
        this.studios = studios;
        this.events = events;
        this.clock = clock;
        this.transaction = new TransactionTemplate(transactions);
    }

    public synchronized StudioDesign change(MemberId owner, StudioDesign design) {
        return Objects.requireNonNull(transaction.execute(status -> {
            Studio found = studios.findActiveByOwner(owner)
                    .orElseThrow(() -> ExceptionCreator.create(StudioErrorCode.NOT_STUDIO_OWNER));
            Studio current = locked(found.id());
            return save(current, current.changeDesign(owner, design));
        }));
    }

    /** Authorization uses the existing DB-backed /api/admin security chain. */
    public synchronized StudioDesign changeAsAdmin(StudioId id, StudioDesign design) {
        return Objects.requireNonNull(transaction.execute(status -> {
            Studio current = locked(id);
            return save(current, current.changeDesignAsAdmin(design));
        }));
    }

    private Studio locked(StudioId id) {
        return studios.lockById(id).orElseThrow(() -> ExceptionCreator.create(CommonErrorCode.NOT_FOUND));
    }

    private StudioDesign save(Studio current, Studio next) {
        if (current.design() == next.design()) return current.design();
        Instant now = clock.instant();
        Instant last = changedAt.get(current.id());
        if (last != null && now.isBefore(last.plusSeconds(10)))
            throw ExceptionCreator.create(StudioErrorCode.DESIGN_RATE_LIMITED);
        studios.save(next);
        events.publishEvent(new StudioDesignChanged(current.id()));
        // Record only after a successful commit; rollback must not consume the cooldown.
        org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(
                new org.springframework.transaction.support.TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        changedAt
                                .entrySet()
                                .removeIf(entry -> !entry.getValue()
                                        .plus(Duration.ofSeconds(10))
                                        .isAfter(now));
                        changedAt.put(current.id(), now);
                    }
                });
        return next.design();
    }
}
