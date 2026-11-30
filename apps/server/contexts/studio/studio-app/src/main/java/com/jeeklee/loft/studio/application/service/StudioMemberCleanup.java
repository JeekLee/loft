package com.jeeklee.loft.studio.application.service;

import com.jeeklee.loft.studio.domain.model.common.MemberId;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Removes a deleted account's regulars and bans rows in every studio. The rows of an ending studio are deleted by
 * {@code StudioAllocationService} itself, in the ending transaction.
 */
@Service
@RequiredArgsConstructor
public class StudioMemberCleanup {
    private final StudioRegularsService studioRegularsService;
    private final StudioBanService studioBanService;

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void deleted(String userId) {
        var member = new MemberId(userId);
        studioRegularsService.deleteMember(member);
        studioBanService.deleteMember(member);
    }
}
