package com.jeeklee.loft.api.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.shared.ratelimit.RateLimited;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.domain.JavaMethod;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

/**
 * Endpoints that name the same {@link RateLimited#key()} share one budget per user (ruling R11), so they must declare
 * the same permits and window: otherwise the budget depends on which endpoint the user called first (M3 final review,
 * deferred V3 M4). Scans every production class of every server module.
 */
class RateLimitKeysTest {

    private static final JavaClasses PRODUCTION_CLASSES = new ClassFileImporter()
            .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
            .withImportOption(
                    location -> !location.contains("/testFixtures/") && !location.contains("-test-fixtures.jar"))
            .importPackages("com.jeeklee.loft");

    @Test
    void everySharedKeyDeclaresOneBudget() {
        Map<String, List<String>> budgets = budgetsByKey(PRODUCTION_CLASSES);

        // The scan must see the annotations at all (an empty import would pass the check below).
        assertThat(budgets).containsKeys("block", "studio-lock", "studio-admin", "voice-token");
        assertThat(budgets.get("block")).hasSize(2);
        assertThat(conflicts(budgets)).isEmpty();
    }

    @Test
    void aKeyDeclaredWithTwoBudgetsIsReported() {
        Map<String, List<String>> budgets =
                budgetsByKey(new ClassFileImporter().importClasses(DriftingEndpoints.class));

        assertThat(conflicts(budgets)).containsOnlyKeys("drift");
    }

    /** Key → the distinct "permits/window" each method declares, with the method names. */
    private static Map<String, List<String>> budgetsByKey(JavaClasses classes) {
        return classes.stream()
                .flatMap(javaClass -> javaClass.getMethods().stream())
                .filter(method -> method.isAnnotatedWith(RateLimited.class))
                .collect(Collectors.groupingBy(
                        method -> method.getAnnotationOfType(RateLimited.class).key(),
                        TreeMap::new,
                        Collectors.mapping(RateLimitKeysTest::describe, Collectors.toList())));
    }

    private static String describe(JavaMethod method) {
        RateLimited limit = method.getAnnotationOfType(RateLimited.class);
        return limit.permits() + "/" + limit.windowSeconds() + "s " + method.getFullName();
    }

    private static Map<String, List<String>> conflicts(Map<String, List<String>> budgets) {
        return budgets.entrySet().stream()
                .filter(entry -> entry.getValue().stream()
                                .map(budget -> budget.substring(0, budget.indexOf(' ')))
                                .distinct()
                                .count()
                        > 1)
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
    }

    @SuppressWarnings("unused")
    private static final class DriftingEndpoints {

        @RateLimited(key = "drift", permits = 10, windowSeconds = 60)
        void add() {}

        @RateLimited(key = "drift", permits = 20, windowSeconds = 60)
        void remove() {}

        @RateLimited(key = "steady", permits = 5, windowSeconds = 60)
        void rename() {}

        @RateLimited(key = "steady", permits = 5, windowSeconds = 60)
        void undo() {}
    }
}
