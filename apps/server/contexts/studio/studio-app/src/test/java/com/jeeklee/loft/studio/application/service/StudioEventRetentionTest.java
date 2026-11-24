package com.jeeklee.loft.studio.application.service;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.jeeklee.loft.studio.application.repository.StudioEventRepository;
import java.time.*;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.*;
import org.springframework.transaction.support.SimpleTransactionStatus;

class StudioEventRetentionTest {
    @Test
    void capsEachRunAtTwoHundredIndependentFiveHundredRowBatches() {
        var repo = mock(StudioEventRepository.class);
        var manager = mock(PlatformTransactionManager.class);
        when(manager.getTransaction(any())).thenAnswer(i -> {
            assertThat(((TransactionDefinition) i.getArgument(0)).getPropagationBehavior())
                    .isEqualTo(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
            return new SimpleTransactionStatus();
        });
        var now = Instant.parse("2026-11-19T12:00:00Z");
        when(repo.purge(now.minus(Duration.ofDays(90)), 500)).thenReturn(500);
        var retention = new StudioEventRetention(
                TransactionalSteps.proxy(new StudioEventRetentionTransactions(repo), manager),
                Clock.fixed(now, ZoneOffset.UTC));
        assertThat(retention.purge()).isEqualTo(100000);
        verify(repo, times(200)).purge(now.minus(Duration.ofDays(90)), 500);
        verify(manager, times(200)).commit(any());
    }

    @Test
    void stopsWhenTheBatchIsNotFull() {
        var repo = mock(StudioEventRepository.class);
        var manager = mock(PlatformTransactionManager.class);
        when(manager.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        when(repo.purge(any(), eq(500))).thenReturn(3);
        assertThat(new StudioEventRetention(
                                TransactionalSteps.proxy(new StudioEventRetentionTransactions(repo), manager),
                                Clock.fixed(Instant.EPOCH, ZoneOffset.UTC))
                        .purge())
                .isEqualTo(3);
        verify(repo).purge(Instant.EPOCH.minus(Duration.ofDays(90)), 500);
        verify(manager).commit(any());
    }
}
