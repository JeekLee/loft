package com.jeeklee.loft.studio.application.service;

import com.jeeklee.loft.studio.application.repository.StudioEventRepository;
import java.time.*;
import java.util.Objects;
import org.springframework.stereotype.Service;
import org.springframework.transaction.*;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class StudioEventRetention {
    private final StudioEventRepository gatherings;
    private final Clock clock;
    private final TransactionTemplate batch;

    public StudioEventRetention(
            StudioEventRepository gatherings,
            @org.springframework.beans.factory.annotation.Qualifier("studioEventClock") Clock clock,
            PlatformTransactionManager manager) {
        this.gatherings = gatherings;
        this.clock = clock;
        batch = new TransactionTemplate(manager);
        batch.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    public int purge() {
        var cutoff = clock.instant().minus(Duration.ofDays(90));
        int total = 0;
        for (int i = 0; i < 200; i++) {
            int removed = Objects.requireNonNull(batch.execute(s -> gatherings.purge(cutoff, 500)));
            total += removed;
            if (removed < 500) break;
        }
        return total;
    }
}
