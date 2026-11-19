package com.jeeklee.loft.gathering.application.service;

import com.jeeklee.loft.gathering.application.port.GatheringPusher;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.*;

@Component
public class GatheringChanges {
    private final GatheringPusher pusher;

    public GatheringChanges(GatheringPusher pusher) {
        this.pusher = pusher;
    }

    public void changed() {
        if (!TransactionSynchronizationManager.isActualTransactionActive())
            throw new IllegalStateException("transaction required");
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                pusher.changed();
            }
        });
    }
}
