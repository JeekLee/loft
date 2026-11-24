package com.jeeklee.loft.studio.application.service;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.jeeklee.loft.studio.application.repository.StudioAnnouncementRepository;
import java.time.*;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;

class StudioAnnouncementRetentionTest {
    private final StudioAnnouncementRepository announcements = mock(StudioAnnouncementRepository.class);
    private final Transactions transactions = new Transactions();
    private final Instant now = Instant.parse("2026-11-11T00:00:00Z");
    private final Instant cutoff = now.minus(Duration.ofDays(30));
    private final StudioAnnouncementRetention retention = new StudioAnnouncementRetention(
            TransactionalSteps.proxy(new StudioAnnouncementRetentionTransactions(announcements), transactions),
            Clock.fixed(now, ZoneOffset.UTC));

    @Test
    void largeHistoryUsesBoundedIndependentTransactionsAndOneClockCutoff() {
        when(announcements.purgeEndedBefore(cutoff, 500)).thenReturn(500, 500, 201);
        var result = retention.purge();
        assertThat(result.deleted()).isEqualTo(1201);
        assertThat(result.batches()).isEqualTo(3);
        verify(announcements, times(3)).purgeEndedBefore(cutoff, 500);
        verifyNoMoreInteractions(announcements);
        assertThat(transactions.begins).isEqualTo(3);
        assertThat(transactions.commits).isEqualTo(3);
    }

    @Test
    void runIsCappedEvenWhenEveryBatchIsFull() {
        when(announcements.purgeEndedBefore(cutoff, 500)).thenReturn(500);
        var result = retention.purge();
        assertThat(result.batches()).isEqualTo(200);
        assertThat(result.deleted()).isEqualTo(100000);
        assertThat(transactions.commits).isEqualTo(200);
    }

    @Test
    void failureRollsBackOnlyTheFailedBatchAndStopsTheRun() {
        when(announcements.purgeEndedBefore(cutoff, 500))
                .thenReturn(500)
                .thenThrow(new IllegalStateException("database"));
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
