package com.jeeklee.loft.studio.application.service;

import com.jeeklee.loft.studio.application.port.StudioEventPusher;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.*;

@Service
@RequiredArgsConstructor
public class StudioEventChanges {
    private final StudioEventPusher pusher;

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
