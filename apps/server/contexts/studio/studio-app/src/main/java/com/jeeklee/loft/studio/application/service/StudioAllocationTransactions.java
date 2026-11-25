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
    private final StudioRepository studioRepository;
    private final ApplicationEventPublisher applicationEventPublisher;

    @Transactional
    public void lock(MemberId owner, String hash) {
        Studio current = studioRepository
                .findActiveByOwner(owner)
                .orElseThrow(() -> ExceptionCreator.create(StudioErrorCode.NOT_STUDIO_OWNER));
        Studio locked = studioRepository.save(current.lock(hash));
        applicationEventPublisher.publishEvent(new StudioLockChanged(locked.id(), true, locked.lockVersion()));
    }
}
