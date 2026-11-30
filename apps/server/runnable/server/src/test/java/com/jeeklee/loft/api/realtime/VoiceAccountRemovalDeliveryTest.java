package com.jeeklee.loft.api.realtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jeeklee.loft.identity.api.event.LegacyProfileEvents;
import com.jeeklee.loft.identity.api.session.AccountSessionsRevoker;
import com.jeeklee.loft.identity.application.event.UserDeletedEvent;
import com.jeeklee.loft.identity.domain.model.user.UserId;
import com.jeeklee.loft.shared.support.event.EventJson;
import com.jeeklee.loft.shared.support.event.EventRegistry;
import com.jeeklee.loft.shared.support.event.InProcessIntegrationEvents;
import com.jeeklee.loft.voice.api.event.VoiceAccountRemoval;
import com.jeeklee.loft.voice.application.service.VoiceService;
import com.jeeklee.loft.world.api.event.WorldIdentityEvents;
import com.jeeklee.loft.world.application.service.WorldSessionService;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.session.FindByIndexNameSessionRepository;
import org.springframework.transaction.event.TransactionalEventListenerFactory;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionSynchronizationUtils;

@ExtendWith(OutputCaptureExtension.class)
class VoiceAccountRemovalDeliveryTest {
    @Test
    void preservesTheBaseAfterCommitHandoffOrderAndDoesNotDeduplicate() {
        delivery(false);
    }

    @Test
    void worldFailureStillRunsVoiceThenSessionsLikeIndependentSpringSynchronizations(CapturedOutput output) {
        delivery(true);
        assertThat(output.getAll())
                .contains("TransactionSynchronization.afterCompletion threw exception", "world deletion failed");
    }

    private static void delivery(boolean worldFails) {
        var effects = new ArrayList<String>();
        var publishingThread = Thread.currentThread();
        var voice = mock(VoiceService.class);
        doAnswer(invocation -> {
                    assertThat(Thread.currentThread()).isSameAs(publishingThread);
                    effects.add("voice");
                    return null;
                })
                .when(voice)
                .removeDeletedUser(anyString());
        var world = mock(WorldSessionService.class);
        doAnswer(invocation -> {
                    assertThat(Thread.currentThread()).isSameAs(publishingThread);
                    effects.add("world");
                    if (worldFails) throw new IllegalStateException("world deletion failed");
                    return null;
                })
                .when(world)
                .removed(anyString());
        var sessions = mock(FindByIndexNameSessionRepository.class);
        when(sessions.findByPrincipalName(anyString())).thenAnswer(invocation -> {
            assertThat(Thread.currentThread()).isSameAs(publishingThread);
            effects.add("sessions");
            return Map.of();
        });
        try (var context = new AnnotationConfigApplicationContext()) {
            context.registerBean(TransactionalEventListenerFactory.class);
            context.registerBean(VoiceService.class, () -> voice);
            context.registerBean(WorldSessionService.class, () -> world);
            context.registerBean(ObjectMapper.class, () -> new ObjectMapper());
            context.registerBean(Clock.class, Clock::systemUTC);
            context.registerBean(EventJson.class);
            context.registerBean(EventRegistry.class);
            context.registerBean(InProcessIntegrationEvents.class);
            context.registerBean(FindByIndexNameSessionRepository.class, () -> sessions);
            // Reverse discovery order deliberately: the registry prerequisite must order world first.
            context.register(
                    VoiceAccountRemoval.class,
                    WorldIdentityEvents.class,
                    LegacyProfileEvents.class,
                    AccountSessionsRevoker.class);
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
            verify(world, times(2)).removed(event.userIdValue());
            assertThat(context.getBean(EventRegistry.class).ordered().stream()
                            .filter(listener -> listener.name().equals("identity.user-deleted"))
                            .map(EventRegistry.Listener::consumer))
                    .containsExactly("world.user-deleted", "voice.user-deleted");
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
            if (commit) TransactionSynchronizationUtils.invokeAfterCommit(synchronizations);
            TransactionSynchronizationUtils.invokeAfterCompletion(
                    synchronizations,
                    commit
                            ? TransactionSynchronization.STATUS_COMMITTED
                            : TransactionSynchronization.STATUS_ROLLED_BACK);
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
            TransactionSynchronizationManager.setActualTransactionActive(false);
        }
    }
}
