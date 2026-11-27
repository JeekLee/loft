package com.jeeklee.loft.identity.application.service;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import com.jeeklee.loft.identity.application.event.AccountDeleted;
import com.jeeklee.loft.identity.application.port.IntegrationEvents;
import com.jeeklee.loft.identity.application.support.IdentityTestUsers;
import com.jeeklee.loft.identity.application.support.InMemoryUserRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.SimpleTransactionStatus;

class AccountDeletionTransactionTest {
    @Test
    void deletionPublishesItsFactAndKeepsTheOldCleanupEvent() {
        var users = new InMemoryUserRepository();
        var user = IdentityTestUsers.user("me");
        users.put(user);
        var events = mock(IntegrationEvents.class);
        var legacy = mock(ApplicationEventPublisher.class);
        var clock = Clock.fixed(Instant.parse("2026-11-27T00:00:00Z"), ZoneOffset.UTC);
        new AccountService(users, legacy, events, clock).delete(user.id());
        verify(events).publish(new AccountDeleted(user.id().value(), clock.millis()));
        verify(legacy).publishEvent(new com.jeeklee.loft.identity.application.event.UserDeletedEvent(user.id()));
    }

    @Test
    void publisherFailureRollsBackTheUseCaseTransaction() {
        var users = new InMemoryUserRepository();
        var user = IdentityTestUsers.user("me");
        users.put(user);
        var events = mock(IntegrationEvents.class);
        var legacy = mock(ApplicationEventPublisher.class);
        var failure = new IllegalStateException("outbox insert failed");
        doThrow(failure).when(events).publish(any());
        var manager = mock(PlatformTransactionManager.class);
        var status = new SimpleTransactionStatus();
        when(manager.getTransaction(any())).thenReturn(status);
        var target = new AccountService(users, legacy, events, Clock.systemUTC());
        var factory = new ProxyFactory(target);
        factory.setProxyTargetClass(true);
        factory.addAdvice(new TransactionInterceptor(manager, new AnnotationTransactionAttributeSource()));
        var service = (AccountService) factory.getProxy();

        assertThatThrownBy(() -> service.delete(user.id())).isSameAs(failure);

        verify(manager).rollback(status);
        verify(manager, never()).commit(any());
        verifyNoInteractions(legacy);
    }
}
