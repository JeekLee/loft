package com.jeeklee.loft.studio.application.service;

import com.jeeklee.loft.studio.application.repository.StudioAnnouncementRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class StudioAnnouncementRetentionTransactions {
    private final StudioAnnouncementRepository announcements;

    public StudioAnnouncementRetentionTransactions(StudioAnnouncementRepository announcements) {
        this.announcements = announcements;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public int purgeBatch(java.time.Instant cutoff, int limit) {
        return announcements.purgeEndedBefore(cutoff, limit);
    }
}
