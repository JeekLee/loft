package com.jeeklee.loft.studio.application.service;

import com.jeeklee.loft.studio.application.dto.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** Parses boundary values before calling the proxied transactional StudioAllocationService. */
@Service
@RequiredArgsConstructor
public class StudioAllocationPresentationService {
    private final StudioAllocationService studioAllocationService;

    public AllocatedStudioData approveApplication(String id, String admin) {
        return AllocatedStudioData.of(
                studioAllocationService.approve(StudioIds.application(id), StudioIds.member(admin)));
    }

    public void rejectApplication(String id, String admin, String reason) {
        studioAllocationService.reject(StudioIds.application(id), StudioIds.member(admin), reason);
    }

    public void revokeStudio(String id, String admin, String reason) {
        studioAllocationService.revoke(StudioIds.studio(id), StudioIds.member(admin), reason);
    }

    public void returnOwnedStudio(String owner) {
        studioAllocationService.returnStudio(StudioIds.member(owner));
    }

    public StudioData renameStudio(String owner, String name) {
        return StudioData.of(studioAllocationService.rename(StudioIds.member(owner), name));
    }

    public void lockStudio(String owner, String password) {
        studioAllocationService.lock(StudioIds.member(owner), password);
    }

    public void unlockStudio(String owner) {
        studioAllocationService.unlock(StudioIds.member(owner));
    }
}
