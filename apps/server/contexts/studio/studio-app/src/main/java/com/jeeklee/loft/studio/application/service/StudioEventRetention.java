package com.jeeklee.loft.studio.application.service;

import java.time.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class StudioEventRetention {
    private final StudioEventRetentionTransactions studioEventRetentionTransactions;

    @org.springframework.beans.factory.annotation.Qualifier("studioEventClock")
    private final Clock clock;

    public int purge() {
        var cutoff = clock.instant().minus(Duration.ofDays(90));
        int total = 0;
        for (int i = 0; i < 200; i++) {
            int removed = studioEventRetentionTransactions.purgeBatch(cutoff, 500);
            total += removed;
            if (removed < 500) break;
        }
        return total;
    }
}
