package com.jeeklee.loft.studio.application.service;

import com.jeeklee.loft.studio.application.port.StudioEventPusher;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.*;

@Component
public class StudioEventChanges {
    private final StudioEventPusher pusher;

    public StudioEventChanges(StudioEventPusher pusher) {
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
