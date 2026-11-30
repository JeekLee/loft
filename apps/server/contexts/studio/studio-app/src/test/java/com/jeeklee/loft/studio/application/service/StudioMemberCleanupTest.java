package com.jeeklee.loft.studio.application.service;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import org.junit.jupiter.api.Test;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionAspectSupport;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;

class StudioMemberCleanupTest {
    @Test
    @SuppressWarnings("deprecation")
    void banFailureRollsBackTheSameNewTransactionAsRegularCleanup() {
        var regulars = mock(StudioRegularsService.class);
        var bans = mock(StudioBanService.class);
        var manager = new Manager();
        var proxy = new ProxyFactory(new StudioMemberCleanup(regulars, bans));
        proxy.addAdvice(new TransactionInterceptor(manager, new AnnotationTransactionAttributeSource()));
        var transactions = new java.util.ArrayList<Object>();
        doAnswer(invocation -> {
                    transactions.add(TransactionAspectSupport.currentTransactionStatus());
                    return null;
                })
                .when(regulars)
                .deleteMember(any());
        var failure = new IllegalStateException("ban deletion failed");
        doAnswer(invocation -> {
                    transactions.add(TransactionAspectSupport.currentTransactionStatus());
                    throw failure;
                })
                .when(bans)
                .deleteMember(any());
        assertThatThrownBy(
                        () -> ((StudioMemberCleanup) proxy.getProxy()).deleted("00000000-0000-0000-0000-000000000001"))
                .isSameAs(failure);
        assertThat(transactions).hasSize(2);
        assertThat(transactions.get(0)).isSameAs(transactions.get(1));
        assertThat(manager.propagation).isEqualTo(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        assertThat(manager.rollbacks).isEqualTo(1);
        assertThat(manager.commits).isZero();
        var order = inOrder(regulars, bans);
        order.verify(regulars).deleteMember(any());
        order.verify(bans).deleteMember(any());
    }

    private static final class Manager extends AbstractPlatformTransactionManager {
        int propagation;
        int commits;
        int rollbacks;

        @Override
        protected Object doGetTransaction() {
            return new Object();
        }

        @Override
        protected void doBegin(Object transaction, TransactionDefinition definition) {
            propagation = definition.getPropagationBehavior();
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
