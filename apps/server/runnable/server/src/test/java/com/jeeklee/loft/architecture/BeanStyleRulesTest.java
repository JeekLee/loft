package com.jeeklee.loft.architecture;

import static org.assertj.core.api.Assertions.assertThat;

import com.tngtech.archunit.core.importer.ClassFileImporter;
import lombok.RequiredArgsConstructor;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.stereotype.Service;

class BeanStyleRulesTest {
    private static final String ROOT = "com.jeeklee.loft.architecture";

    @Test
    void autowiredIsRejectedOnConstructorsFieldsAndMethods() {
        for (Class<?> type : new Class<?>[] {ConstructorAutowired.class, FieldAutowired.class, MethodAutowired.class}) {
            assertThat(ArchitectureRules.noAutowired(ROOT)
                            .evaluate(new ClassFileImporter().importClasses(type))
                            .hasViolation())
                    .isTrue();
        }
    }

    @Test
    void handWrittenAndMultipleConstructorsAreRejected() {
        for (Class<?> type : new Class<?>[] {Manual.class, Multiple.class}) {
            assertThat(ArchitectureRules.beansUseLombokConstructors(ROOT)
                            .evaluate(new ClassFileImporter().importClasses(type))
                            .hasViolation())
                    .isTrue();
        }
    }

    @Test
    void lombokAndStatelessBeansPass() {
        assertThat(ArchitectureRules.beansUseLombokConstructors(ROOT)
                        .evaluate(new ClassFileImporter().importClasses(Generated.class, Stateless.class))
                        .hasViolation())
                .isFalse();
    }

    @Test
    void componentInApplicationServiceIsRejectedAndServicePasses() {
        var result = ArchitectureRules.applicationBeansAreServices("com.jeeklee.archfixture.beanstyle")
                .evaluate(new ClassFileImporter().importPackages("com.jeeklee.archfixture.beanstyle"));
        assertThat(result.hasViolation()).isTrue();
        assertThat(result.getFailureReport().toString())
                .contains("WrongComponent")
                .doesNotContain("CorrectService");
    }

    @Test
    void lombokCopiesQualifierAndValueToSpringConstructorParameters() {
        var chosen = java.time.Clock.fixed(java.time.Instant.EPOCH, java.time.ZoneOffset.UTC);
        try (var context = new org.springframework.context.annotation.AnnotationConfigApplicationContext()) {
            context.registerBean("chosenClock", java.time.Clock.class, () -> chosen);
            context.registerBean("otherClock", java.time.Clock.class, java.time.Clock::systemUTC);
            context.registerBean(AnnotatedDependencies.class);
            context.refresh();
            var bean = context.getBean(AnnotatedDependencies.class);
            assertThat(bean.clock).isSameAs(chosen);
            assertThat(bean.enabled).isTrue();
        }
    }

    @RequiredArgsConstructor
    static class AnnotatedDependencies {
        @org.springframework.beans.factory.annotation.Qualifier("chosenClock")
        private final java.time.Clock clock;

        @org.springframework.beans.factory.annotation.Value("true")
        private final boolean enabled;
    }

    @Component
    static class ConstructorAutowired {
        @Autowired
        ConstructorAutowired(String value) {}
    }

    @Component
    static class FieldAutowired {
        @Autowired
        String value;
    }

    @Component
    static class MethodAutowired {
        @Autowired
        void value(String value) {}
    }

    @Component
    static class Manual {
        private final String value;

        Manual(String value) {
            this.value = value;
        }
    }

    @Component
    static class Multiple {
        Multiple() {}

        Multiple(String value) {}
    }

    @Service
    @RequiredArgsConstructor
    static class Generated {
        private final String value;
    }

    @Component
    static class Stateless {}
}
