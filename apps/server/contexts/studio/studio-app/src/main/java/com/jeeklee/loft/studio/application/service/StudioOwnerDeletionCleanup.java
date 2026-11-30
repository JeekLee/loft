package com.jeeklee.loft.studio.application.service;

import com.jeeklee.loft.studio.domain.model.common.MemberId;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * Return an owner's allocation in the deleting transaction; normal StudioReturned cleanup closes playback. The use
 * case takes the allocation lock before it looks for the studio, so an approval of the same account that is still
 * in flight either commits first (and its studio is returned here) or waits and is refused with {@code STU-040}
 * (TD-015).
 */
@Service
@RequiredArgsConstructor
public class StudioOwnerDeletionCleanup {
    private final StudioAllocationService studioAllocationService;

    public void deleted(String userId) {
        studioAllocationService.returnStudioOfDeletedAccount(new MemberId(userId));
    }
}
