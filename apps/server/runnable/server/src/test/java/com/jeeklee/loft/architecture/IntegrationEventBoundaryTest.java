package com.jeeklee.loft.architecture;

import static org.assertj.core.api.Assertions.assertThat;

import com.tngtech.archunit.core.importer.ClassFileImporter;
import org.junit.jupiter.api.Test;

class IntegrationEventBoundaryTest {
    @Test
    void rejectsAppToEventAndEventToApp() {
        for (Class<?> fixture : new Class<?>[] {
            com.jeeklee.loft.archfixture.social.application.AppUsesEvent.class,
            com.jeeklee.loft.archfixture.shared.support.event.EventUsesApp.class
        }) {
            assertThat(ArchitectureRules.integrationEventBoundaries("com.jeeklee.loft.archfixture")
                            .evaluate(new ClassFileImporter()
                                    .importClasses(
                                            fixture,
                                            com.jeeklee.loft.archfixture.shared.support.event.FixtureEvent.class))
                            .hasViolation())
                    .isTrue();
        }
    }

    @Test
    void allowsApiToEvent() {
        assertThat(ArchitectureRules.integrationEventBoundaries("com.jeeklee.loft.archfixture")
                        .evaluate(new ClassFileImporter()
                                .importClasses(
                                        com.jeeklee.loft.archfixture.social.api.ApiUsesEvent.class,
                                        com.jeeklee.loft.archfixture.shared.support.event.FixtureEvent.class))
                        .hasViolation())
                .isFalse();
    }

    @Test
    void rejectsProtocolAndRealtimeEvenWithoutTheirProductionModules() {
        var result = ArchitectureRules.integrationEventBoundaries("com.jeeklee.loft.archfixture")
                .evaluate(new ClassFileImporter()
                        .importClasses(
                                com.jeeklee.loft.archfixture.shared.support.event.EventUsesForbiddenShared.class,
                                com.jeeklee.loft.archfixture.protocol.FixtureProtocol.class,
                                com.jeeklee.loft.archfixture.shared.support.realtime.FixtureRealtime.class));
        assertThat(result.hasViolation()).isTrue();
        assertThat(result.getFailureReport().toString()).contains("FixtureProtocol", "FixtureRealtime");
    }
}
