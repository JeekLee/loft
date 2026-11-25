package com.jeeklee.loft.architecture;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.shared.support.security.annotation.RequireAuthority;
import com.jeeklee.loft.shared.support.security.enums.Authority;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import java.lang.reflect.Method;
import java.util.Arrays;
import org.junit.jupiter.api.Test;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

class AdminAuthorityArchitectureTest {
    static final ArchRule ADMIN_ENDPOINTS_REQUIRE_ADMIN = classes()
            .that()
            .areMetaAnnotatedWith(org.springframework.stereotype.Controller.class)
            .or()
            .areAnnotatedWith(org.springframework.stereotype.Controller.class)
            .should(new ArchCondition<JavaClass>("guard every /api/admin mapping with ADMIN") {
                @Override
                public void check(JavaClass item, ConditionEvents events) {
                    Class<?> type = item.reflect();
                    var mappings = new Mappings();
                    for (Method method : org.springframework.util.ReflectionUtils.getAllDeclaredMethods(type)) {
                        RequestMappingInfo info = mappings.mapping(method, type);
                        if (info == null
                                || info.getPatternValues().stream()
                                        .noneMatch(path -> path.equals("/api/admin") || path.startsWith("/api/admin/")))
                            continue;
                        RequireAuthority guard = method.getAnnotation(RequireAuthority.class);
                        if (guard == null) guard = type.getAnnotation(RequireAuthority.class);
                        boolean admin = guard != null
                                && Arrays.asList(guard.value()).contains(Authority.ADMIN)
                                && !java.lang.reflect.Modifier.isFinal(type.getModifiers())
                                && !java.lang.reflect.Modifier.isFinal(method.getModifiers());
                        events.add(new SimpleConditionEvent(
                                item,
                                admin,
                                type.getName() + "#" + method.getName() + " " + info.getPatternValues()
                                        + " requires @RequireAuthority(ADMIN)"));
                    }
                }
            });

    @Test
    void everyAdminEndpointIsGuardedIncludingInterfaceMappings() {
        ADMIN_ENDPOINTS_REQUIRE_ADMIN.check(new ClassFileImporter()
                .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
                .importPackages("com.jeeklee.loft"));
    }

    @Test
    void removingTheGuardIsRedIncludingAnInheritedMapping() {
        var classes = new ClassFileImporter()
                .importClasses(
                        com.jeeklee.archfixture.security.GuardedController.class,
                        com.jeeklee.archfixture.security.UnguardedController.class);
        var result = ADMIN_ENDPOINTS_REQUIRE_ADMIN.evaluate(classes);
        assertThat(result.hasViolation()).isTrue();
        assertThat(result.getFailureReport().getDetails())
                .hasSize(1)
                .first()
                .asString()
                .contains("UnguardedController", "requires @RequireAuthority(ADMIN)");
    }

    static class Mappings extends RequestMappingHandlerMapping {
        @org.jspecify.annotations.Nullable
        RequestMappingInfo mapping(Method method, Class<?> type) {
            return getMappingForMethod(method, type);
        }
    }
}
