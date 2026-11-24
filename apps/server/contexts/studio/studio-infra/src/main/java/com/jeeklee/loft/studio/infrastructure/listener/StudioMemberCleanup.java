package com.jeeklee.loft.studio.infrastructure.listener;

import com.jeeklee.loft.identity.application.event.UserDeletedEvent;
import com.jeeklee.loft.studio.application.service.StudioBanService;
import com.jeeklee.loft.studio.application.service.StudioRegularsService;
import com.jeeklee.loft.studio.domain.model.common.MemberId;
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
public class StudioMemberCleanup {
    private final StudioRegularsService regulars;
    private final StudioBanService bans;

    public StudioMemberCleanup(StudioRegularsService regulars, StudioBanService bans) {
        this.regulars = regulars;
        this.bans = bans;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void deleted(UserDeletedEvent event) {
        var member = new MemberId(event.userId().value());
        regulars.deleteMember(member);
        bans.deleteMember(member);
    }
}
