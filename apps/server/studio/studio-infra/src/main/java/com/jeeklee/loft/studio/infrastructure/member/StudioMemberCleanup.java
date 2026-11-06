package com.jeeklee.loft.studio.infrastructure.member;

import com.jeeklee.loft.identity.application.event.UserDeletedEvent;
import com.jeeklee.loft.studio.application.event.StudioReturned;
import com.jeeklee.loft.studio.application.event.StudioRevoked;
import com.jeeklee.loft.studio.application.service.StudioBanService;
import com.jeeklee.loft.studio.application.service.StudioRegularsService;
import com.jeeklee.loft.studio.domain.model.MemberId;
import com.jeeklee.loft.studio.domain.model.StudioId;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
public class StudioMemberCleanup {
    private final StudioRegularsService regulars;
    private final StudioBanService bans;

    public StudioMemberCleanup(StudioRegularsService regulars, StudioBanService bans) {
        this.regulars = regulars;
        this.bans = bans;
    }

    @TransactionalEventListener(phase = TransactionPhase.BEFORE_COMMIT)
    public void returned(StudioReturned event) {
        ended(event.studioId());
    }

    @TransactionalEventListener(phase = TransactionPhase.BEFORE_COMMIT)
    public void revoked(StudioRevoked event) {
        ended(event.studioId());
    }

    private void ended(StudioId studio) {
        regulars.deleteStudio(studio);
        bans.deleteStudio(studio);
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void deleted(UserDeletedEvent event) {
        var member = new MemberId(event.userId().value());
        regulars.deleteMember(member);
        bans.deleteMember(member);
    }
}
