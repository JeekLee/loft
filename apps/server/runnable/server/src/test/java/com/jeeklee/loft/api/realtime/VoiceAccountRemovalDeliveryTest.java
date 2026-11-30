package com.jeeklee.loft.api.realtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

import com.jeeklee.loft.identity.api.event.LegacyProfileEvents;
import com.jeeklee.loft.identity.api.session.AccountSessionsRevoker;
import com.jeeklee.loft.identity.application.event.UserDeletedEvent;
import com.jeeklee.loft.identity.domain.model.user.UserId;
import com.jeeklee.loft.shared.support.event.InProcessIntegrationEvents;
import com.jeeklee.loft.voice.api.event.VoiceAccountRemoval;
import com.jeeklee.loft.voice.application.service.VoiceService;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.FilterType;
import org.springframework.session.FindByIndexNameSessionRepository;
import org.springframework.transaction.event.TransactionalEventListenerFactory;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

class VoiceAccountRemovalDeliveryTest {
    @Configuration(proxyBeanMethods = false)
    @ComponentScan(
            basePackages = "com.jeeklee.loft",
            useDefaultFilters = false,
            includeFilters =
                    @ComponentScan.Filter(
                            type = FilterType.ASSIGNABLE_TYPE,
                            classes = {
                                VoiceAccountRemoval.class,
                                LegacyProfileEvents.class,
                                AccountSessionsRevoker.class
                            }))
    static class Listeners {}

    @Test
    void preservesTheBaseAfterCommitHandoffOrderAndDoesNotDeduplicate() {
        var effects = new ArrayList<String>();
        var voice = mock(VoiceService.class);
        doAnswer(invocation -> {
                    effects.add("voice");
                    return null;
                })
                .when(voice)
                .removeDeletedUser(anyString());
        var events = mock(InProcessIntegrationEvents.class);
        doAnswer(invocation -> {
                    effects.add("world");
                    return null;
                })
                .when(events)
                .publish(anyString(), any());
        var sessions = mock(FindByIndexNameSessionRepository.class);
        when(sessions.findByPrincipalName(anyString())).thenAnswer(invocation -> {
            effects.add("sessions");
            return Map.of();
        });
        try (var context = new AnnotationConfigApplicationContext()) {
            context.registerBean(TransactionalEventListenerFactory.class);
            context.registerBean(VoiceService.class, () -> voice);
            context.registerBean(InProcessIntegrationEvents.class, () -> events);
            context.registerBean(FindByIndexNameSessionRepository.class, () -> sessions);
            context.register(Listeners.class);
            context.refresh();
            var event = new UserDeletedEvent(new UserId("00000000-0000-0000-0000-000000000001"));
            context.publishEvent(event);
            assertThat(effects).isEmpty();
            deliver(context, event, false, effects);
            assertThat(effects).isEmpty();
            deliver(context, event, true, effects);
            assertThat(effects).containsExactly("world", "voice", "sessions");
            effects.clear();
            deliver(context, event, true, effects);
            assertThat(effects).containsExactly("world", "voice", "sessions");
            verify(voice, times(2)).removeDeletedUser(event.userIdValue());
        }
    }

    private static void deliver(
            AnnotationConfigApplicationContext context, UserDeletedEvent event, boolean commit, List<String> effects) {
        TransactionSynchronizationManager.setActualTransactionActive(true);
        TransactionSynchronizationManager.initSynchronization();
        try {
            context.publishEvent(event);
            assertThat(effects).isEmpty();
            var synchronizations = TransactionSynchronizationManager.getSynchronizations();
            for (var synchronization : synchronizations) {
                synchronization.beforeCommit(false);
                synchronization.beforeCompletion();
            }
            assertThat(effects).isEmpty();
            for (var synchronization : synchronizations) {
                if (commit) synchronization.afterCommit();
                synchronization.afterCompletion(
                        commit
                                ? TransactionSynchronization.STATUS_COMMITTED
                                : TransactionSynchronization.STATUS_ROLLED_BACK);
            }
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
            TransactionSynchronizationManager.setActualTransactionActive(false);
        }
    }
}
