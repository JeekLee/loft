package com.jeeklee.loft.api.realtime;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jeeklee.loft.identity.api.event.LegacyProfileEvents;
import com.jeeklee.loft.identity.api.session.AccountSessionsRevoker;
import com.jeeklee.loft.identity.application.event.UserDeletedEvent;
import com.jeeklee.loft.identity.domain.model.user.UserId;
import com.jeeklee.loft.shared.support.event.*;
import java.time.Clock;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.session.FindByIndexNameSessionRepository;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.event.TransactionalEventListenerFactory;
import org.springframework.transaction.support.*;

/** Actual production bridge/registry, independently reversed discovery, and real Spring commit/rollback lifecycle. */
@ExtendWith(OutputCaptureExtension.class)
class UserDeletionDeliveryTest {
    private static final String USER = "00000000-0000-0000-0000-000000000001";
    private static final List<String> CLASSES = List.of(
            "studio.StudioApplicationDeletionCleanup",
            "studio.StudioEventLifecycle",
            "studio.StudioMemberCleanup",
            "social.BlockAccountDeletionCleanup",
            "social.MessageAccountDeletionCleanup",
            "social.SocialAccountDeletionCleanup",
            "notification.NotificationAccountDeletionCleanup",
            "bulletin.BulletinAccountDeletionCleanup",
            "track.TrackAccountDeletionCleanup",
            "studio.StudioOwnerDeletionCleanup");
    private static final List<String> ORDER = List.of(
            "studio.owner-deleting",
            "world",
            "voice",
            "bulletin.user-deleted",
            "sessions",
            "notification.user-deleted",
            "social.blocks-deleted",
            "social.messages-deleted",
            "social.account-deleted",
            "studio.application-deleted",
            "studio.events-owner-deleted",
            "studio.member-deleted",
            "track.user-deleted");

    @Test
    void phasesOrderThreadFallbackRollbackAndDuplicateBehavior() throws Exception {
        try (var fixture = new Fixture(-1)) {
            fixture.context.publishEvent(fixture.event);
            assertThat(fixture.effects).isEmpty();
            fixture.transaction.executeWithoutResult(status -> {
                fixture.context.publishEvent(fixture.event);
                assertThat(fixture.effects).isEmpty();
                status.setRollbackOnly();
            });
            assertThat(fixture.effects).isEmpty();
            fixture.commit();
            assertThat(fixture.effects).containsExactlyElementsOf(ORDER);
            fixture.effects.clear();
            fixture.commit();
            assertThat(fixture.effects).containsExactlyElementsOf(ORDER);
            assertThat(fixture.manager.commits).isEqualTo(2);
            assertThat(fixture.manager.rollbacks).isEqualTo(1);
        }
    }

    @Test
    void beforeCommitFailureRollsBackDeletionAndRunsNoCompletionConsumer() throws Exception {
        try (var fixture = new Fixture(9)) {
            assertThatThrownBy(fixture::commit).isSameAs(fixture.failure);
            assertThat(fixture.effects).containsExactly("studio.owner-deleting");
            assertThat(fixture.manager.commits).isZero();
            assertThat(fixture.manager.rollbacks).isEqualTo(1);
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1, 2, 3, 4, 5, 6, 7, 8})
    void eachAfterCommitConsumerFailureIsIsolatedAndNeverRollsBackDeletion(int failing, CapturedOutput output)
            throws Exception {
        try (var fixture = new Fixture(failing)) {
            assertThatCode(fixture::commit).doesNotThrowAnyException();
            assertThat(fixture.effects).containsExactlyElementsOf(ORDER);
            assertThat(fixture.manager.commits).isEqualTo(1);
            assertThat(fixture.manager.rollbacks).isZero();
            assertThat(output.getAll())
                    .contains("java.lang.IllegalStateException: cleanup failed")
                    .doesNotContain("Integration handler failed");
            if (Set.of(0, 3, 4, 8).contains(failing)) {
                assertThat(output.getAll())
                        .doesNotContain("TransactionSynchronization.afterCompletion threw exception");
                String expected = switch (failing) {
                    case 0 -> "Account deleted but its pending studio application could not be removed";
                    case 3 -> "Account deleted but its blocks could not be removed";
                    case 4 -> "Message cleanup of a deleted account failed; its messages remain";
                    case 8 -> "Account deleted but its library could not be removed";
                    default -> throw new AssertionError();
                };
                assertThat(output.getAll()).containsOnlyOnce(expected);
            } else {
                assertThat(output.getAll())
                        .containsOnlyOnce("TransactionSynchronization.afterCompletion threw exception");
            }
        }
    }

    private static final class Fixture implements AutoCloseable {
        final AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext();
        final List<String> effects = new ArrayList<>();
        final RuntimeException failure = new IllegalStateException("cleanup failed");
        final Manager manager = new Manager();
        final TransactionTemplate transaction = new TransactionTemplate(manager);
        final UserDeletedEvent event = new UserDeletedEvent(new UserId(USER));

        @SuppressWarnings({"unchecked", "rawtypes"})
        Fixture(int failing) throws Exception {
            var thread = Thread.currentThread();
            context.registerBean(TransactionalEventListenerFactory.class);
            context.registerBean(ObjectMapper.class, () -> new ObjectMapper());
            context.registerBean(Clock.class, Clock::systemUTC);
            context.registerBean(EventJson.class);
            context.registerBean(EventRegistry.class);
            context.registerBean(InProcessIntegrationEvents.class);
            var world = mock(com.jeeklee.loft.world.application.service.WorldSessionService.class);
            doAnswer(invocation -> {
                        assertThat(Thread.currentThread()).isSameAs(thread);
                        effects.add("world");
                        return null;
                    })
                    .when(world)
                    .removed(USER);
            var voice = mock(com.jeeklee.loft.voice.application.service.VoiceService.class);
            doAnswer(invocation -> {
                        assertThat(Thread.currentThread()).isSameAs(thread);
                        effects.add("voice");
                        return null;
                    })
                    .when(voice)
                    .removeDeletedUser(USER);
            context.registerBean(com.jeeklee.loft.world.application.service.WorldSessionService.class, () -> world);
            context.registerBean(com.jeeklee.loft.voice.application.service.VoiceService.class, () -> voice);
            context.register(
                    com.jeeklee.loft.voice.api.event.VoiceAccountRemoval.class,
                    com.jeeklee.loft.world.api.event.WorldIdentityEvents.class);
            var sessions = mock(FindByIndexNameSessionRepository.class);
            when(sessions.findByPrincipalName(USER)).thenAnswer(invocation -> {
                effects.add("sessions");
                return Map.of();
            });
            context.registerBean(FindByIndexNameSessionRepository.class, () -> sessions);
            context.register(LegacyProfileEvents.class, AccountSessionsRevoker.class);
            for (int i = CLASSES.size() - 1; i >= 0; i--) {
                var parts = CLASSES.get(i).split("\\.");
                var type = Class.forName("com.jeeklee.loft." + parts[0] + ".api.event." + parts[1]);
                var method = Arrays.stream(type.getDeclaredMethods())
                        .filter(m -> m.isAnnotationPresent(IntegrationEventListener.class))
                        .findFirst()
                        .orElseThrow();
                var id = method.getAnnotation(IntegrationEventListener.class).consumer();
                var dependency = type.getDeclaredConstructors()[0].getParameterTypes()[0];
                boolean fail = i == failing;
                var constructor = dependency.getDeclaredConstructors()[0];
                var arguments = new ArrayList<Object>();
                for (var service : constructor.getParameterTypes())
                    arguments.add(mock(service, invocation -> {
                        if (invocation.getMethod().getDeclaringClass() == Object.class)
                            return org.mockito.Answers.RETURNS_DEFAULTS.answer(invocation);
                        assertThat(Thread.currentThread()).isSameAs(thread);
                        assertThat(TransactionSynchronizationManager.isActualTransactionActive())
                                .isTrue();
                        if (!effects.contains(id)) effects.add(id);
                        if (fail) throw failure;
                        return org.mockito.Answers.RETURNS_DEFAULTS.answer(invocation);
                    }));
                var app = constructor.newInstance(arguments.toArray());
                context.registerBean(dependency.getName(), (Class) dependency, () -> app);
                context.register(type);
            }
            context.refresh();
            assertThat(context.getBean(EventRegistry.class).ordered().stream()
                            .filter(l -> l.name().equals("identity.user-deleted-cleanup"))
                            .map(EventRegistry.Listener::consumer))
                    .containsExactlyElementsOf(ORDER.subList(5, ORDER.size()));
        }

        void commit() {
            transaction.executeWithoutResult(status -> context.publishEvent(event));
        }

        @Override
        public void close() {
            context.close();
        }
    }

    private static final class Manager extends AbstractPlatformTransactionManager {
        int commits;
        int rollbacks;

        @Override
        protected Object doGetTransaction() {
            return new Object();
        }

        @Override
        protected void doBegin(Object transaction, TransactionDefinition definition) {}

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
