package com.jeeklee.loft.studio.application.service;

import com.jeeklee.loft.shared.exception.ExceptionCreator;
import com.jeeklee.loft.studio.application.event.StudioLockChanged;
import com.jeeklee.loft.studio.application.repository.StudioRepository;
import com.jeeklee.loft.studio.domain.exception.StudioErrorCode;
import com.jeeklee.loft.studio.domain.model.common.MemberId;
import com.jeeklee.loft.studio.domain.model.studio.Studio;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Database step after password hashing outside the transaction. */
@Service
@RequiredArgsConstructor
public class StudioAllocationTransactions {
    private final StudioRepository studios;
    private final ApplicationEventPublisher events;

    @Transactional
    public void lock(MemberId owner, String hash) {
        Studio current = studios.findActiveByOwner(owner)
                .orElseThrow(() -> ExceptionCreator.create(StudioErrorCode.NOT_STUDIO_OWNER));
        Studio locked = studios.save(current.lock(hash));
        events.publishEvent(new StudioLockChanged(locked.id(), true, locked.lockVersion()));
    }
}
