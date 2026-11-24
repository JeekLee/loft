package com.jeeklee.loft.notification.application.service;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.jeeklee.loft.notification.application.repository.NotificationRepository;
import java.time.*;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;

class NotificationRetentionTest {
    private final NotificationRepository notifications = mock(NotificationRepository.class);
    private final Transactions transactions = new Transactions();
    private final Instant now = Instant.parse("2026-11-11T00:00:00Z");
    private final Instant cutoff = now.minus(Duration.ofDays(30));
    private final NotificationRetention retention = new NotificationRetention(
            TransactionalSteps.proxy(new NotificationRetentionTransactions(notifications), transactions),
            Clock.fixed(now, ZoneOffset.UTC));

    @Test
    void largeHistoryUsesBoundedIndependentTransactionsAndOneClockCutoff() {
        when(notifications.purgeBefore(cutoff, 500)).thenReturn(500, 500, 201);
        var result = retention.purge();
        assertThat(result.deleted()).isEqualTo(1201);
        assertThat(result.batches()).isEqualTo(3);
        verify(notifications, times(3)).purgeBefore(cutoff, 500);
        verifyNoMoreInteractions(notifications);
        assertThat(transactions.begins).isEqualTo(3);
        assertThat(transactions.commits).isEqualTo(3);
    }

    @Test
    void runIsCappedEvenWhenEveryBatchIsFull() {
        when(notifications.purgeBefore(cutoff, 500)).thenReturn(500);
        var result = retention.purge();
        assertThat(result.batches()).isEqualTo(200);
        assertThat(result.deleted()).isEqualTo(100000);
        assertThat(transactions.commits).isEqualTo(200);
    }

    @Test
    void failureRollsBackOnlyTheFailedBatchAndStopsTheRun() {
        when(notifications.purgeBefore(cutoff, 500)).thenReturn(500).thenThrow(new IllegalStateException("database"));
        assertThatThrownBy(retention::purge)
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("database");
        assertThat(transactions.begins).isEqualTo(2);
        assertThat(transactions.commits).isEqualTo(1);
        assertThat(transactions.rollbacks).isEqualTo(1);
    }

    private static class Transactions extends AbstractPlatformTransactionManager {
        int begins;
        int commits;
        int rollbacks;

        @Override
        protected Object doGetTransaction() {
            return new Object();
        }

        @Override
        protected void doBegin(Object transaction, TransactionDefinition definition) {
            assertThat(definition.getPropagationBehavior()).isEqualTo(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
            begins++;
        }

        @Override
        protected void doCommit(DefaultTransactionStatus status) {
            commits++;
        }

        @Override
        protected void doRollback(DefaultTransactionStatus status) {
            rollbacks++;
        }
    }
}
