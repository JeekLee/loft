package com.jeeklee.loft.studio.infrastructure.listener;

import com.jeeklee.loft.identity.application.event.UserDeletedEvent;
import com.jeeklee.loft.studio.application.service.StudioBanService;
import com.jeeklee.loft.studio.application.service.StudioRegularsService;
import com.jeeklee.loft.studio.domain.model.common.MemberId;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Removes a deleted account's regulars and bans rows in every studio. The rows of an ending studio are deleted by
 * {@code StudioAllocationService} itself, in the ending transaction.
 */
@Component
@RequiredArgsConstructor
public class StudioMemberCleanup {
    private final StudioRegularsService studioRegularsService;
    private final StudioBanService studioBanService;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void deleted(UserDeletedEvent event) {
        var member = new MemberId(event.userId().value());
        studioRegularsService.deleteMember(member);
        studioBanService.deleteMember(member);
    }
}
