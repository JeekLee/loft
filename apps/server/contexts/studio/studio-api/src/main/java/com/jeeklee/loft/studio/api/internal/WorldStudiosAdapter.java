package com.jeeklee.loft.studio.api.internal;

import com.jeeklee.loft.studio.application.dto.*;
import com.jeeklee.loft.studio.application.service.*;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class WorldStudiosAdapter implements WorldStudios {
    private final StudioQueryPresentationService studioQueryPresentationService;
    private final StudioAccessService studioAccessService;

    @Override
    public List<Studio> directory() {
        return studioQueryPresentationService.directoryData().stream()
                .map(WorldStudiosAdapter::studio)
                .toList();
    }

    @Override
    public List<Integer> floors() {
        return studioQueryPresentationService.floorNumbers();
    }

    @Override
    public Optional<Studio> owned(String owner) {
        return studioQueryPresentationService.ownedActiveData(owner).map(WorldStudiosAdapter::studio);
    }

    @Override
    public Admission admit(String studio, String user, String password) {
        return switch (studioAccessService.admitMember(studio, user, password)) {
            case PasswordCheck.Banned c -> new Admission("BANNED", 0, c.retryAfterMinutes());
            case PasswordCheck.Privileged c -> new Admission("PRIVILEGED", 0, 0);
            case PasswordCheck.Required c -> new Admission("NONE", 0, 0);
            case PasswordCheck.Ok c -> new Admission("OK", c.lockVersion(), 0);
            case PasswordCheck.Wrong c -> new Admission("WRONG", 0, 0);
            case PasswordCheck.RateLimited c -> new Admission("RATE_LIMITED", 0, 0);
            case PasswordCheck.NotLocked c -> new Admission("NONE", 0, 0);
            case PasswordCheck.NotFound c -> new Admission("NONE", 0, 0);
        };
    }

    private static Studio studio(StudioData c) {
        return new Studio(
                c.studioId(),
                c.kind(),
                c.floor(),
                c.slot(),
                c.name(),
                c.ownerId(),
                c.locked(),
                c.plateColor(),
                c.doorIntro(),
                c.doorPhotoVersion(),
                c.design(),
                c.lockVersion(),
                c.announcementsRevision());
    }
}
