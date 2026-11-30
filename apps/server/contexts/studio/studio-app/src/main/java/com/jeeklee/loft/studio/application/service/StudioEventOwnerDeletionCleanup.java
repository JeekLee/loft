package com.jeeklee.loft.studio.application.service;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class StudioEventOwnerDeletionCleanup {
    private final StudioEventService studioEventService;

    public void deleted(String userId) {
        studioEventService.deleteOwner(UUID.fromString(userId));
    }
}
