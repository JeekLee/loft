package com.jeeklee.loft.studio.application.service;

import com.jeeklee.loft.studio.application.repository.StudioEventRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class StudioEventRetentionTransactions {
    private final StudioEventRepository gatherings;

    public StudioEventRetentionTransactions(StudioEventRepository gatherings) {
        this.gatherings = gatherings;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public int purgeBatch(java.time.Instant cutoff, int limit) {
        return gatherings.purge(cutoff, limit);
    }
}
