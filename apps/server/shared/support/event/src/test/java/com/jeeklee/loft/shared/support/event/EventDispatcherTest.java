package com.jeeklee.loft.shared.support.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.Mockito.*;

import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.boot.actuate.health.Status;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.event.ContextRefreshedEvent;

class EventDispatcherTest {
    private final EventStore eventStore = mock(EventStore.class);
    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withUserConfiguration(EventDispatcher.class, EventHealth.class)
            .withBean(EventStore.class, () -> eventStore)
            .withBean(EventProperties.class, EventProperties::defaults)
            .withBean(BestEffortEvents.class, () -> mock(BestEffortEvents.class));

    @Test
    void disabledDispatcherDoesNotRegisterPollCleanOrWakeAndHealthDoesNotQueryTheDatabase() {
        contextRunner.withPropertyValues("loft.events.dispatcher-enabled=false").run(context -> {
            var dispatcher = context.getBean(EventDispatcher.class);
            dispatcher.onApplicationEvent(new ContextRefreshedEvent(context));
            dispatcher.wakeup();

            assertThat(dispatcher.enabled()).isFalse();
            assertThat(dispatcher.lastSuccess()).isNull();
            var health = context.getBean(EventHealth.class).health();
            assertThat(health.getStatus()).isEqualTo(Status.UNKNOWN);
            assertThat(health.getDetails()).containsEntry("dispatcherEnabled", false);
            verifyNoInteractions(eventStore);
        });
    }

    @Test
    void dispatcherRemainsEnabledByDefaultAndStartsOnlyOnce() {
        contextRunner.run(context -> {
            var dispatcher = context.getBean(EventDispatcher.class);
            dispatcher.onApplicationEvent(new ContextRefreshedEvent(context));

            assertThat(dispatcher.enabled()).isTrue();
            await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> {
                assertThat(dispatcher.lastSuccess()).isNotNull();
                verify(eventStore, atLeastOnce()).claim(anyInt());
            });
            verify(eventStore).registerConsumers();
        });
    }

    @Test
    void databaseCleanedTestsCanExplicitlyEnableTheDispatcher() {
        contextRunner.withPropertyValues("loft.events.dispatcher-enabled=true").run(context -> {
            assertThat(context.getBean(EventDispatcher.class).enabled()).isTrue();
            await().atMost(Duration.ofSeconds(5))
                    .untilAsserted(() -> verify(eventStore, atLeastOnce()).claim(anyInt()));
            verify(eventStore).registerConsumers();
        });
    }
}
