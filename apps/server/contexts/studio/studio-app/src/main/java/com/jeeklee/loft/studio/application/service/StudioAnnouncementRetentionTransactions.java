package com.jeeklee.loft.studio.application.service;

import com.jeeklee.loft.studio.application.repository.StudioAnnouncementRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class StudioAnnouncementRetentionTransactions {
    private final StudioAnnouncementRepository studioAnnouncementRepository;

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public int purgeBatch(java.time.Instant cutoff, int limit) {
        return studioAnnouncementRepository.purgeEndedBefore(cutoff, limit);
    }
}
