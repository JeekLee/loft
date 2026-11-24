// Explicit exceptions and rule scope: docs/ARCHITECTURE_EXCEPTIONS.md (update together).
package com.jeeklee.loft.architecture;

import static org.assertj.core.api.Assertions.assertThat;

import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.Test;

class QueryDslArchitectureTest {
    @Test
    void productionUsesJpaAndKeepsQuerydslInInfrastructure() {
        var classes = new ClassFileImporter()
                .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
                .withImportOption(
                        location -> !location.contains("/testFixtures/") && !location.contains("-test-fixtures.jar"))
                .importPackages(ArchitectureRules.ROOT_PACKAGE);
        ArchitectureRules.NO_CONTEXT_JDBC.check(classes);
        ArchitectureRules.QUERYDSL_ONLY_IN_INFRASTRUCTURE.check(classes);
    }

    @Test
    void jdbcTemplateViolationFailsTheBan() {
        jdbcViolation(com.jeeklee.archfixture.track.infrastructure.repository.UsesJdbcTemplate.class);
    }

    @Test
    void jdbcClientViolationFailsTheBan() {
        jdbcViolation(com.jeeklee.archfixture.track.infrastructure.repository.UsesJdbcClient.class);
    }

    @Test
    void namedJdbcViolationFailsTheBan() {
        jdbcViolation(com.jeeklee.archfixture.track.infrastructure.repository.UsesNamedJdbc.class);
    }

    private void jdbcViolation(Class<?> fixture) {
        var result = ArchitectureRules.noContextJdbc("com.jeeklee.archfixture")
                .evaluate(new ClassFileImporter().importClasses(fixture));
        assertThat(result.hasViolation()).isTrue();
        assertThat(result.getFailureReport().toString()).contains("QueryDSL/JPA", fixture.getSimpleName());
    }

    @Test
    void querydslInApplicationFailsPlacementRule() {
        var classes =
                new ClassFileImporter().importClasses(com.jeeklee.archfixture.track.application.LeaksQuerydsl.class);
        var result = ArchitectureRules.querydslOnlyInInfrastructure("com.jeeklee.archfixture")
                .evaluate(classes);
        assertThat(result.hasViolation()).isTrue();
        assertThat(result.getFailureReport().toString()).contains("..infrastructure..", "LeaksQuerydsl");
    }

    @Test
    void querydslInInfrastructurePassesAndPlainApplicationPasses() {
        var classes = new ClassFileImporter()
                .importClasses(
                        com.jeeklee.archfixture.track.infrastructure.dao.UsesQuerydsl.class,
                        com.jeeklee.archfixture.track.application.PlainApplication.class);
        assertThat(ArchitectureRules.querydslOnlyInInfrastructure("com.jeeklee.archfixture")
                        .evaluate(classes)
                        .hasViolation())
                .isFalse();
        assertThat(ArchitectureRules.noContextJdbc("com.jeeklee.archfixture")
                        .evaluate(classes)
                        .hasViolation())
                .isFalse();
    }
}
