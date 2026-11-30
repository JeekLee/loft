package com.jeeklee.loft.studio.infrastructure.scheduler;

import com.jeeklee.loft.studio.application.port.StudioAnnouncementPushes;
import com.jeeklee.loft.studio.application.port.StudioGatheringPushes;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class StudioPushScheduler {
    private final StudioAnnouncementPushes studioAnnouncementPushes;
    private final StudioGatheringPushes studioGatheringPushes;

    @Scheduled(fixedDelay = 1000)
    public void announcements() {
        studioAnnouncementPushes.flush();
    }

    @Scheduled(fixedDelay = 1000)
    public void gatherings() {
        studioGatheringPushes.flush();
    }
}
