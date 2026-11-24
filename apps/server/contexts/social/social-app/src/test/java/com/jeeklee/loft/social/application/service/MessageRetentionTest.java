package com.jeeklee.loft.social.application.service;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.jeeklee.loft.social.application.repository.ConversationRepository;
import java.time.*;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.*;
import org.springframework.transaction.support.SimpleTransactionStatus;

class MessageRetentionTest {
    private final ConversationRepository conversations = mock(ConversationRepository.class);
    private final PlatformTransactionManager manager = mock(PlatformTransactionManager.class);
    private final Instant now = Instant.parse("2026-11-24T00:00:00Z");
    private final Instant cutoff = now.minus(MessageViews.RETENTION);
    private final MessageRetention retention = new MessageRetention(
            TransactionalSteps.proxy(new MessageRetentionTransactions(conversations), manager),
            Clock.fixed(now, ZoneOffset.UTC));

    MessageRetentionTest() {
        when(manager.getTransaction(any())).thenAnswer(invocation -> {
            TransactionDefinition definition = invocation.getArgument(0);
            assertThat(definition.getPropagationBehavior()).isEqualTo(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
            assertThat(definition.getIsolationLevel()).isEqualTo(TransactionDefinition.ISOLATION_DEFAULT);
            assertThat(definition.isReadOnly()).isFalse();
            return new SimpleTransactionStatus();
        });
    }

    @Test
    void failedConversationBatchLeavesTheEarlierMessageBatchesCommitted() {
        when(conversations.purgeMessages(cutoff, 500)).thenReturn(500, 1);
        when(conversations.purgeConversations(cutoff, 500)).thenThrow(new IllegalStateException("database"));
        assertThatThrownBy(retention::purge).hasMessage("database");
        var order = inOrder(conversations);
        order.verify(conversations, times(2)).purgeMessages(cutoff, 500);
        order.verify(conversations).purgeConversations(cutoff, 500);
        verify(manager, times(2)).commit(any());
        verify(manager).rollback(any());
    }

    @Test
    void messageBatchesUseTheSharedTwoHundredBatchBudgetBeforeConversations() {
        when(conversations.purgeMessages(cutoff, 500)).thenReturn(500);
        assertThat(retention.purge()).isEqualTo(new MessageRetention.Result(100000, 0, 200));
        verify(conversations, times(200)).purgeMessages(cutoff, 500);
        verify(conversations, never()).purgeConversations(any(), anyInt());
        verify(manager, times(200)).commit(any());
    }
}
