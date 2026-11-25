package com.jeeklee.loft.studio.application.service;

import com.jeeklee.loft.studio.application.repository.StudioEventRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class StudioEventRetentionTransactions {
    private final StudioEventRepository studioEventRepository;

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public int purgeBatch(java.time.Instant cutoff, int limit) {
        return studioEventRepository.purge(cutoff, limit);
    }
}
