package com.jeeklee.loft.api.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

import com.jeeklee.loft.gathering.api.e2e.E2eGatheringClock;
import com.jeeklee.loft.gathering.api.e2e.E2eGatheringClockController;
import com.jeeklee.loft.gathering.application.port.GatheringPusher;
import java.time.Clock;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.server.ResponseStatusException;

class GatheringClockProfileTest {
    @Test
    void productionHasOnlyTheSystemClockAndNoControlEndpoint() {
        try (var context = context(false)) {
            assertThat(context.getBeansOfType(Clock.class)).hasSize(1);
            assertThat(context.getBean("gatheringClock")).isSameAs(context.getBean("clock"));
            assertThat(context.getBeansOfType(E2eGatheringClock.class)).isEmpty();
            assertThat(context.getBeansOfType(E2eGatheringClockController.class))
                    .isEmpty();
        }
    }

    @Test
    void advancingGatheringTimeDoesNotAdvanceTheGlobalClockAndResetRestoresIt() {
        try (var context = context(true)) {
            var global = context.getBean("clock", Clock.class);
            var gathering = context.getBean(E2eGatheringClock.class);
            gathering.advance(600_000);
            assertThat(Duration.between(global.instant(), gathering.instant()).toMillis())
                    .isBetween(599_900L, 600_100L);
            assertThatThrownBy(() -> gathering.advance(-1)).isInstanceOf(IllegalArgumentException.class);
            gathering.reset();
            assertThat(Duration.between(global.instant(), gathering.instant())
                            .abs()
                            .toMillis())
                    .isLessThan(100);
            assertThat(context.getBeansOfType(E2eGatheringClockController.class))
                    .hasSize(1);
        }
    }

    @Test
    void controlRejectsNonLoopbackAndBackwardRequests() throws Exception {
        var clock = new E2eGatheringClock();
        var controller = new E2eGatheringClockController(clock, mock(GatheringPusher.class));
        var request = new MockHttpServletRequest();
        request.setRemoteAddr("192.0.2.1");
        assertThatThrownBy(() -> controller.control(new E2eGatheringClockController.Control(1, false), request))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        error -> assertThat(error.getStatusCode().value()).isEqualTo(403));
        request.setRemoteAddr("127.0.0.1");
        assertThatThrownBy(() -> controller.control(new E2eGatheringClockController.Control(-1, false), request))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        error -> assertThat(error.getStatusCode().value()).isEqualTo(400));
        assertThatThrownBy(() -> controller.control(new E2eGatheringClockController.Control(1, true), request))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        error -> assertThat(error.getStatusCode().value()).isEqualTo(400));
    }

    private AnnotationConfigApplicationContext context(boolean e2e) {
        var context = new AnnotationConfigApplicationContext();
        if (e2e) context.getEnvironment().setActiveProfiles("e2e");
        context.registerBean(GatheringPusher.class, () -> mock(GatheringPusher.class));
        context.register(ClockConfig.class, E2eGatheringClock.class, E2eGatheringClockController.class);
        context.refresh();
        return context;
    }
}
