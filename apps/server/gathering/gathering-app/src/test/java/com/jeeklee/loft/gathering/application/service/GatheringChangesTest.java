package com.jeeklee.loft.gathering.application.service;

import static org.mockito.Mockito.*;

import com.jeeklee.loft.gathering.application.port.GatheringPusher;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.*;

class GatheringChangesTest {
    private final GatheringPusher pusher = mock(GatheringPusher.class);
    private final GatheringChanges changes = new GatheringChanges(pusher);
    private final TransactionTemplate tx = new TransactionTemplate(new AbstractPlatformTransactionManager() {
        @Override
        protected Object doGetTransaction() {
            return new Object();
        }

        @Override
        protected void doBegin(Object transaction, TransactionDefinition definition) {}

        @Override
        protected void doCommit(DefaultTransactionStatus status) {}

        @Override
        protected void doRollback(DefaultTransactionStatus status) {}
    });

    @Test
    void publishesOnlyAfterCommit() {
        tx.executeWithoutResult(status -> {
            changes.changed();
            verifyNoInteractions(pusher);
        });
        verify(pusher).changed();
    }

    @Test
    void rollbackNeverCallsThePusher() {
        tx.executeWithoutResult(status -> {
            changes.changed();
            status.setRollbackOnly();
        });
        verifyNoInteractions(pusher);
    }
}
