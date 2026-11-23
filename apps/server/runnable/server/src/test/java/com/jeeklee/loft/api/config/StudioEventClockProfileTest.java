package com.jeeklee.loft.api.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

import com.jeeklee.loft.studio.api.e2e.E2eStudioEventClock;
import com.jeeklee.loft.studio.api.e2e.E2eStudioEventClockController;
import com.jeeklee.loft.studio.application.port.StudioEventPusher;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockServletContext;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

class StudioEventClockProfileTest {
    @Test
    void productionHasNoMutableClockOrControlEndpoint() {
        try (var context = context(false)) {
            assertThat(context.getBean(Clock.class)).isSameAs(context.getBean("clock"));
            assertThat(context.getBean("studioEventClock", Clock.class).getZone())
                    .isEqualTo(ZoneOffset.UTC);
            assertThat(context.getBeansOfType(E2eStudioEventClock.class)).isEmpty();
            assertThat(context.getBeansOfType(E2eStudioEventClockController.class))
                    .isEmpty();
        }
    }

    @Test
    void productionWebContextHasNoControlRouteWhileE2eRegistersPostRoute() {
        for (boolean e2e : new boolean[] {false, true}) {
            try (var context = new AnnotationConfigWebApplicationContext()) {
                context.setServletContext(new MockServletContext());
                context.getEnvironment().setActiveProfiles(e2e ? "e2e" : "prod");
                context.getEnvironment()
                        .getPropertySources()
                        .addFirst(new org.springframework.core.env.MapPropertySource(
                                "features", java.util.Map.of("loft.features.studio-events", true)));
                context.register(
                        WebConfig.class,
                        ClockConfig.class,
                        E2eStudioEventClock.class,
                        E2eStudioEventClockController.class);
                context.refresh();
                var mappings = context.getBean(RequestMappingHandlerMapping.class)
                        .getHandlerMethods()
                        .keySet();
                assertThat(mappings.stream()
                                .anyMatch(
                                        mapping -> mapping.getPatternValues().contains("/api/admin/e2e/gathering-clock")
                                                && mapping.getMethodsCondition()
                                                        .getMethods()
                                                        .contains(RequestMethod.POST)))
                        .as("POST control route under profile %s", e2e ? "e2e" : "prod")
                        .isEqualTo(e2e);
                assertThat(context.getBeansOfType(E2eStudioEventClock.class)).hasSize(e2e ? 1 : 0);
                assertThat(context.getBeansOfType(E2eStudioEventClockController.class))
                        .hasSize(e2e ? 1 : 0);
            }
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    @EnableWebMvc
    static class WebConfig {
        @Bean
        StudioEventPusher gatheringPusher() {
            return mock(StudioEventPusher.class);
        }
    }

    @Test
    void advancingGatheringTimeDoesNotAdvanceTheGlobalClockAndResetRestoresIt() {
        try (var context = context(true)) {
            Instant original = Instant.parse("2026-11-19T12:00:00Z");
            var global = Clock.fixed(original, ZoneOffset.UTC);
            context.getDefaultListableBeanFactory().destroySingleton("clock");
            context.getDefaultListableBeanFactory().registerSingleton("clock", global);
            var gathering = context.getBean(E2eStudioEventClock.class);
            assertThat(context.getBean(Clock.class)).isSameAs(global);
            gathering.advance(600_000);
            assertThat(global.instant()).isEqualTo(original);
            assertThat(gathering.instant()).isEqualTo(original.plusMillis(600_000));
            assertThatThrownBy(() -> gathering.advance(-1)).isInstanceOf(IllegalArgumentException.class);
            gathering.reset();
            assertThat(global.instant()).isEqualTo(original);
            assertThat(gathering.instant()).isEqualTo(original);
            assertThat(context.getBeansOfType(E2eStudioEventClockController.class))
                    .hasSize(1);
        }
    }

    @Test
    void controlRejectsNonLoopbackAndBackwardRequests() throws Exception {
        try (var context = context(true)) {
            var controller = context.getBean(E2eStudioEventClockController.class);
            var request = new MockHttpServletRequest();
            request.setRemoteAddr("192.0.2.1");
            assertThatThrownBy(() -> controller.control(new E2eStudioEventClockController.Control(1, false), request))
                    .isInstanceOfSatisfying(
                            ResponseStatusException.class,
                            error -> assertThat(error.getStatusCode().value()).isEqualTo(403));
            request.setRemoteAddr("127.0.0.1");
            assertThatThrownBy(() -> controller.control(new E2eStudioEventClockController.Control(-1, false), request))
                    .isInstanceOfSatisfying(
                            ResponseStatusException.class,
                            error -> assertThat(error.getStatusCode().value()).isEqualTo(400));
            assertThatThrownBy(() -> controller.control(new E2eStudioEventClockController.Control(1, true), request))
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
            assertThat(context.getBean("studioEventClock", Clock.class).instant())
                    .isEqualTo(fixed.instant());
        }
    }

    @Test
    void defaultGatheringClockFollowsALateClockReplacement() {
        try (var context = context(false)) {
            var gathering = context.getBean("studioEventClock", Clock.class);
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
            assertThat(context.getBeansOfType(E2eStudioEventClockController.class))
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
        context.registerBean(StudioEventPusher.class, () -> mock(StudioEventPusher.class));
        context.register(ClockConfig.class, E2eStudioEventClock.class, E2eStudioEventClockController.class);
        context.refresh();
        return context;
    }
}
