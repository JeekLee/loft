package com.jeeklee.loft.support;

import com.jeeklee.loft.api.LoftApplication;
import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

/**
 * Boots the full application on a random port against the shared PostgreSQL container, with the
 * same Flyway migrations as production. Tables in the {@code loft} schema are truncated after each
 * test. Runs only under {@code ./gradlew integrationTest}.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Documented
// classes is explicit: LoftApplication lives in com.jeeklee.loft.api, so tests in other packages
// (e.g. com.jeeklee.loft.<bc>) would not find it by the upward package search.
// Google client placeholders: production has no defaults (fails fast), tests never talk to Google.
@SpringBootTest(
        classes = LoftApplication.class,
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
            "spring.security.oauth2.client.registration.google.client-id=test-client-id",
            "spring.security.oauth2.client.registration.google.client-secret=test-client-secret"
        })
@Tag("integration")
@Import({TestContainersConfig.class, DatabaseCleaner.class, CommittedEventRecorder.class})
@ExtendWith(DatabaseCleaner.AfterEachExtension.class)
public @interface IntegrationTest {}
