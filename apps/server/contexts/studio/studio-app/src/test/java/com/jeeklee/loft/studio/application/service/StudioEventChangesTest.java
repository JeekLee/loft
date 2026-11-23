package com.jeeklee.loft.studio.application.service;

import static org.mockito.Mockito.*;

import com.jeeklee.loft.studio.application.port.StudioEventPusher;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.*;

class StudioEventChangesTest {
    private final StudioEventPusher pusher = mock(StudioEventPusher.class);
    private final StudioEventChanges changes = new StudioEventChanges(pusher);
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
