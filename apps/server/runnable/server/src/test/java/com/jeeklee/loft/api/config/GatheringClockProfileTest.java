package com.jeeklee.loft.api.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

import com.jeeklee.loft.gathering.api.e2e.E2eGatheringClock;
import com.jeeklee.loft.gathering.api.e2e.E2eGatheringClockController;
import com.jeeklee.loft.gathering.application.port.GatheringPusher;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.server.ResponseStatusException;

class GatheringClockProfileTest {
    @Test
    void productionHasNoMutableClockOrControlEndpoint() {
        try (var context = context(false)) {
            assertThat(context.getBean(Clock.class)).isSameAs(context.getBean("clock"));
            assertThat(context.getBean("gatheringClock", Clock.class).getZone()).isEqualTo(ZoneOffset.UTC);
            assertThat(context.getBeansOfType(E2eGatheringClock.class)).isEmpty();
            assertThat(context.getBeansOfType(E2eGatheringClockController.class))
                    .isEmpty();
        }
    }

    @Test
    void advancingGatheringTimeDoesNotAdvanceTheGlobalClockAndResetRestoresIt() {
        try (var context = context(true)) {
            Instant original = Instant.parse("2026-11-19T12:00:00Z");
            var global = Clock.fixed(original, ZoneOffset.UTC);
            context.getDefaultListableBeanFactory().destroySingleton("clock");
            context.getDefaultListableBeanFactory().registerSingleton("clock", global);
            var gathering = context.getBean(E2eGatheringClock.class);
            assertThat(context.getBean(Clock.class)).isSameAs(global);
            gathering.advance(600_000);
            assertThat(global.instant()).isEqualTo(original);
            assertThat(gathering.instant()).isEqualTo(original.plusMillis(600_000));
            assertThatThrownBy(() -> gathering.advance(-1)).isInstanceOf(IllegalArgumentException.class);
            gathering.reset();
            assertThat(global.instant()).isEqualTo(original);
            assertThat(gathering.instant()).isEqualTo(original);
            assertThat(context.getBeansOfType(E2eGatheringClockController.class))
                    .hasSize(1);
        }
    }

    @Test
    void controlRejectsNonLoopbackAndBackwardRequests() throws Exception {
        try (var context = context(true)) {
            var controller = context.getBean(E2eGatheringClockController.class);
            var request = new MockHttpServletRequest();
            request.setRemoteAddr("192.0.2.1");
            assertThatThrownBy(() -> controller.control(new E2eGatheringClockController.Control(1, false), request))
                    .isInstanceOfSatisfying(
                            ResponseStatusException.class,
                            error -> assertThat(error.getStatusCode().value()).isEqualTo(403));
            request.setRemoteAddr("127.0.0.1");
            assertThatThrownBy(() -> controller.control(new E2eGatheringClockController.Control(-1, false), request))
                    .isInstanceOfSatisfying(
                            ResponseStatusException.class,
                            error -> assertThat(error.getStatusCode().value()).isEqualTo(400));
            assertThatThrownBy(() -> controller.control(new E2eGatheringClockController.Control(1, true), request))
                    .isInstanceOfSatisfying(
                            ResponseStatusException.class,
                            error -> assertThat(error.getStatusCode().value()).isEqualTo(400));
        }
    }

    @Test
    void defaultGatheringClockFollowsAnExistingPrimaryTestClock() {
        try (var context = new AnnotationConfigApplicationContext(ClockConfig.class, FixedClockConfig.class)) {
            var fixed = context.getBean("fixedClock", Clock.class);
            assertThat(context.getBean(Clock.class)).isSameAs(fixed);
            assertThat(context.getBean("gatheringClock", Clock.class).instant()).isEqualTo(fixed.instant());
        }
    }

    @Test
    void defaultGatheringClockFollowsALateClockReplacement() {
        try (var context = context(false)) {
            var gathering = context.getBean("gatheringClock", Clock.class);
            var fixed = Clock.fixed(Instant.parse("2030-01-01T00:00:00Z"), ZoneOffset.UTC);
            context.getDefaultListableBeanFactory().destroySingleton("clock");
            context.getDefaultListableBeanFactory().registerSingleton("clock", fixed);
            assertThat(gathering.instant()).isEqualTo(fixed.instant());
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class FixedClockConfig {
        @Bean
        @Primary
        Clock fixedClock() {
            return Clock.fixed(Instant.parse("2026-11-19T12:00:00Z"), ZoneOffset.UTC);
        }
    }

    @Test
    void disabledEventsHaveNoTimeControlEndpointEvenUnderE2e() {
        try (var context = context(true, false)) {
            assertThat(context.getBeansOfType(E2eGatheringClockController.class))
                    .isEmpty();
        }
    }

    private AnnotationConfigApplicationContext context(boolean e2e) {
        return context(e2e, true);
    }

    private AnnotationConfigApplicationContext context(boolean e2e, boolean enabled) {
        var context = new AnnotationConfigApplicationContext();
        if (e2e) context.getEnvironment().setActiveProfiles("e2e");
        context.getEnvironment()
                .getPropertySources()
                .addFirst(new org.springframework.core.env.MapPropertySource(
                        "features", java.util.Map.of("loft.features.studio-events", enabled)));
        context.registerBean(GatheringPusher.class, () -> mock(GatheringPusher.class));
        context.register(ClockConfig.class, E2eGatheringClock.class, E2eGatheringClockController.class);
        context.refresh();
        return context;
    }
}
