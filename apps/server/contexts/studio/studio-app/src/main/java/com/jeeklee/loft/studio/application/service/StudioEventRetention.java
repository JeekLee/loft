package com.jeeklee.loft.studio.application.service;

import java.time.*;
import org.springframework.stereotype.Service;

@Service
public class StudioEventRetention {
    private final StudioEventRetentionTransactions transactions;
    private final Clock clock;

    public StudioEventRetention(
            StudioEventRetentionTransactions transactions,
            @org.springframework.beans.factory.annotation.Qualifier("studioEventClock") Clock clock) {
        this.transactions = transactions;
        this.clock = clock;
    }

    public int purge() {
        var cutoff = clock.instant().minus(Duration.ofDays(90));
        int total = 0;
        for (int i = 0; i < 200; i++) {
            int removed = transactions.purgeBatch(cutoff, 500);
            total += removed;
            if (removed < 500) break;
        }
        return total;
    }
}
