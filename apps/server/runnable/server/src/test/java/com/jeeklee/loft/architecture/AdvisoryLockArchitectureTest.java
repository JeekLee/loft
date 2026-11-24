// Explicit exceptions and rule scope: docs/ARCHITECTURE_EXCEPTIONS.md (update together).
package com.jeeklee.loft.architecture;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.methods;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.shared.lock.AdvisoryLock;
import com.tngtech.archunit.core.domain.*;
import com.tngtech.archunit.core.importer.*;
import com.tngtech.archunit.lang.*;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

class AdvisoryLockArchitectureTest {
    private static final ArchRule NO_PROGRAMMATIC_TRANSACTIONS = noClasses()
            .that()
            .resideInAPackage("..application..")
            .should()
            .dependOnClassesThat()
            .belongToAnyOf(
                    org.springframework.transaction.support.TransactionTemplate.class,
                    org.springframework.transaction.support.TransactionOperations.class,
                    org.springframework.transaction.PlatformTransactionManager.class);

    @Test
    void applicationModulesDeclareTransactionBoundaries() {
        NO_PROGRAMMATIC_TRANSACTIONS.check(production);
    }

    @Test
    void programmaticTransactionRuleRejectsEveryForbiddenType() {
        var result = NO_PROGRAMMATIC_TRANSACTIONS.evaluate(
                new ClassFileImporter().importPackages("com.jeeklee.archfixture.programmatic"));
        assertThat(result.hasViolation()).isTrue();
        assertThat(result.getFailureReport().getDetails())
                .anyMatch(detail -> detail.contains("TransactionTemplate"))
                .anyMatch(detail -> detail.contains("TransactionOperations"))
                .anyMatch(detail -> detail.contains("PlatformTransactionManager"));
    }

    private final JavaClasses production = new ClassFileImporter()
            .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
            .withImportOption(
                    location -> !location.contains("/testFixtures/") && !location.contains("-test-fixtures.jar"))
            .importPackages(ArchitectureRules.ROOT_PACKAGE);

    private static final ArchRule DECLARATIONS = methods()
            .that()
            .areAnnotatedWith(AdvisoryLock.class)
            .should()
            .bePublic()
            .andShould(new ArchCondition<JavaMethod>("belong to a transactional Spring bean") {
                @Override
                public void check(JavaMethod method, ConditionEvents events) {
                    JavaClass owner = method.getOwner();
                    boolean bean = owner.isAnnotatedWith(Component.class) || owner.isMetaAnnotatedWith(Component.class);
                    boolean transactional = method.isAnnotatedWith(Transactional.class)
                            || java.util.stream.Stream.concat(
                                            java.util.stream.Stream.of(owner), owner.getAllRawSuperclasses().stream())
                                    .anyMatch(c -> c.isAnnotatedWith(Transactional.class));
                    events.add(new SimpleConditionEvent(
                            method,
                            bean && transactional,
                            method.getFullName() + " must be on a transactional Spring bean"));
                }
            });

    private static final ArchRule TRANSACTION_STEPS = classes()
            .that()
            .haveSimpleNameEndingWith("Transactions")
            .and()
            .resideInAPackage("..application.service..")
            .should(new ArchCondition<JavaClass>("be referenced only by application services of the same BC") {
                @Override
                public void check(JavaClass step, ConditionEvents events) {
                    String boundary = step.getPackageName()
                            .substring(0, step.getPackageName().indexOf(".application.service"));
                    String allowed = boundary + ".application.service";
                    for (Dependency dependency : step.getDirectDependenciesToSelf()) {
                        String origin = dependency.getOriginClass().getPackageName();
                        boolean sameServices = origin.equals(allowed) || origin.startsWith(allowed + ".");
                        events.add(new SimpleConditionEvent(dependency, sameServices, dependency.getDescription()));
                    }
                }
            });

    @Test
    void transactionStepsStayBehindTheirOwnApplicationServices() {
        TRANSACTION_STEPS.check(production);
    }

    @Test
    void transactionStepRuleRejectsApiAndOtherBoundedContexts() {
        var fixtures = new ClassFileImporter().importPackages("com.jeeklee.archfixture.transactions");
        var result = TRANSACTION_STEPS.evaluate(fixtures);
        assertThat(result.hasViolation()).isTrue();
        assertThat(result.getFailureReport().getDetails())
                .anyMatch(detail -> detail.contains("ApiCaller"))
                .anyMatch(detail -> detail.contains("OtherContextCaller"))
                .noneMatch(detail -> detail.contains("AllowedCaller"));
    }

    @Test
    void annotationRequiresPublicTransactionalBeanMethod() {
        DECLARATIONS.check(production);
    }

    @Test
    void advisorySqlLivesOnlyInTheSharedComponent() {
        classes()
                .should(new ArchCondition<JavaClass>("keep advisory SQL in PgAdvisoryLocks") {
                    @Override
                    public void check(JavaClass type, ConditionEvents events) {
                        if (type.getName().equals("com.jeeklee.loft.shared.setting.database.lock.PgAdvisoryLocks"))
                            return;
                        try (var in =
                                type.getSource().orElseThrow().getUri().toURL().openStream()) {
                            // SQL string constants remain in the class constant pool, including concatenated literals.
                            boolean sql = new String(in.readAllBytes(), StandardCharsets.ISO_8859_1)
                                    .toLowerCase(java.util.Locale.ROOT)
                                    .contains("pg_advisory");
                            events.add(new SimpleConditionEvent(type, !sql, type.getName() + " embeds advisory SQL"));
                        } catch (java.io.IOException e) {
                            throw new AssertionError("Cannot inspect " + type.getName(), e);
                        }
                    }
                })
                .check(production);
    }

    @Test
    void invalidDeclarationFails() {
        assertThat(DECLARATIONS
                        .evaluate(new ClassFileImporter().importClasses(Invalid.class))
                        .hasViolation())
                .isTrue();
    }

    static class Invalid {
        @AdvisoryLock(namespace = com.jeeklee.loft.shared.lock.LockNamespace.SOCIAL, key = "'global'")
        void missingTransaction() {}
    }
}
