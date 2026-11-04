package dev.jeeklee.loft.architecture;

import static org.assertj.core.api.Assertions.assertThat;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.EvaluationResult;
import dev.jeeklee.loft.archfixture.admin.application.AdminReport;
import dev.jeeklee.loft.archfixture.api.FixtureWiring;
import dev.jeeklee.loft.archfixture.playback.application.QueueReportsToAdmin;
import dev.jeeklee.loft.archfixture.playback.application.QueueUsesInfrastructure;
import dev.jeeklee.loft.archfixture.playback.application.QueueUsesStudio;
import dev.jeeklee.loft.archfixture.playback.infrastructure.QueueRow;
import dev.jeeklee.loft.archfixture.shared.FixtureShared;
import dev.jeeklee.loft.archfixture.shared.SharedLeaksIntoStudio;
import dev.jeeklee.loft.archfixture.studio.application.StudioCallsWiring;
import dev.jeeklee.loft.archfixture.studio.domain.StudioComponent;
import dev.jeeklee.loft.archfixture.studio.domain.StudioEntity;
import dev.jeeklee.loft.archfixture.studio.domain.StudioId;
import dev.jeeklee.loft.archfixture.studio.domain.StudioJson;
import dev.jeeklee.loft.archfixture.studio.domain.StudioPolicy;
import dev.jeeklee.loft.archfixture.studio.infrastructure.StudioDefaultRow;
import dev.jeeklee.loft.archfixture.studio.infrastructure.StudioGetterRow;
import dev.jeeklee.loft.archfixture.studio.infrastructure.StudioOrdinalRow;
import dev.jeeklee.loft.archfixture.studio.infrastructure.StudioRow;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * Proves each rule in {@link ArchitectureRules} catches a violation (and does not flag compliant code), using
 * fixtures under {@code dev.jeeklee.loft.archfixture} as a stand-in package root.
 */
class ArchitectureRulesSelfTest {

    private static final ArchitectureRules.RuleSet RULES = ArchitectureRules.forRoot("dev.jeeklee.loft.archfixture");

    private static JavaClasses classes(Class<?>... types) {
        return new ClassFileImporter().importClasses(types);
    }

    private static EvaluationResult evaluate(ArchRule rule, Class<?>... types) {
        return rule.evaluate(classes(types));
    }

    @Nested
    class BcSlicesRespectContextMap {

        @Test
        void flagsDependencyOutsideTheAllowList() {
            EvaluationResult result =
                    evaluate(RULES.bcSlicesRespectContextMap(), QueueReportsToAdmin.class, AdminReport.class);

            assertThat(result.hasViolation()).isTrue();
            assertThat(result.getFailureReport().toString()).contains("playback -> admin");
        }

        @Test
        void flagsSharedDependingOnABoundedContext() {
            EvaluationResult result =
                    evaluate(RULES.bcSlicesRespectContextMap(), SharedLeaksIntoStudio.class, StudioId.class);

            assertThat(result.hasViolation()).isTrue();
            assertThat(result.getFailureReport().toString()).contains("shared -> studio");
        }

        @Test
        void flagsBoundedContextDependingOnTheCompositionRoot() {
            EvaluationResult result =
                    evaluate(RULES.bcSlicesRespectContextMap(), StudioCallsWiring.class, FixtureWiring.class);

            assertThat(result.hasViolation()).isTrue();
            assertThat(result.getFailureReport().toString()).contains("studio -> api");
        }

        @Test
        void allowsListedDirectionAndShared() {
            EvaluationResult result = evaluate(
                    RULES.bcSlicesRespectContextMap(), QueueUsesStudio.class, StudioId.class, FixtureShared.class);

            assertThat(result.hasViolation()).isFalse();
        }

        @Test
        void ignoresTheCompositionRootAsDependencySource() {
            // A class outside the 8 BCs + shared (here: the fixture composition root) is not a slice.
            EvaluationResult result = evaluate(RULES.bcSlicesRespectContextMap(), FixtureWiring.class);

            assertThat(result.hasViolation()).isFalse();
        }
    }

    @Nested
    class DomainIsFrameworkFree {

        @Test
        void flagsJpaOnDomainClass() {
            assertThat(evaluate(RULES.domainIsFrameworkFree(), StudioEntity.class)
                            .hasViolation())
                    .isTrue();
        }

        @Test
        void flagsJacksonOnDomainClass() {
            assertThat(evaluate(RULES.domainIsFrameworkFree(), StudioJson.class).hasViolation())
                    .isTrue();
        }

        @Test
        void flagsSpringOnNonServiceDomainClass() {
            assertThat(evaluate(RULES.domainIsFrameworkFree(), StudioComponent.class)
                            .hasViolation())
                    .isTrue();
        }

        @Test
        void allowsPlainDomainClassAndServiceDomainService() {
            assertThat(evaluate(RULES.domainIsFrameworkFree(), StudioId.class, StudioPolicy.class)
                            .hasViolation())
                    .isFalse();
        }
    }

    @Nested
    class EnumsPersistedAsString {

        @Test
        void flagsExplicitOrdinal() {
            assertThat(evaluate(RULES.enumsPersistedAsString(), StudioOrdinalRow.class)
                            .hasViolation())
                    .isTrue();
        }

        @Test
        void flagsBareEnumeratedWhichDefaultsToOrdinal() {
            assertThat(evaluate(RULES.enumsPersistedAsString(), StudioDefaultRow.class)
                            .hasViolation())
                    .isTrue();
        }

        @Test
        void flagsOrdinalOnGetter() {
            assertThat(evaluate(RULES.enumsPersistedAsString(), StudioGetterRow.class)
                            .hasViolation())
                    .isTrue();
        }

        @Test
        void allowsString() {
            assertThat(evaluate(RULES.enumsPersistedAsString(), StudioRow.class).hasViolation())
                    .isFalse();
        }
    }

    @Nested
    class ApplicationDoesNotDependOnInfrastructure {

        @Test
        void flagsApplicationDependingOnInfrastructure() {
            assertThat(evaluate(
                                    RULES.applicationDoesNotDependOnInfrastructure(),
                                    QueueUsesInfrastructure.class,
                                    QueueRow.class)
                            .hasViolation())
                    .isTrue();
        }

        @Test
        void flagsApplicationDependingOnApi() {
            assertThat(evaluate(
                                    RULES.applicationDoesNotDependOnInfrastructure(),
                                    StudioCallsWiring.class,
                                    FixtureWiring.class)
                            .hasViolation())
                    .isTrue();
        }

        @Test
        void allowsApplicationDependingOnDomainAndShared() {
            assertThat(evaluate(
                                    RULES.applicationDoesNotDependOnInfrastructure(),
                                    QueueUsesStudio.class,
                                    StudioId.class,
                                    FixtureShared.class)
                            .hasViolation())
                    .isFalse();
        }
    }
}
