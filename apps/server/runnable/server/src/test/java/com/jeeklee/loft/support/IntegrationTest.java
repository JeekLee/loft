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
// LiveKit placeholders likewise (the dev profile's defaults read infra/.env, which tests do not load).
@SpringBootTest(
        classes = LoftApplication.class,
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
            // Generic database-cleaned tests do not exercise durable dispatch. Its poller takes delivery/event
            // table locks in the opposite order to TRUNCATE, even on an empty outbox. Event tests opt in explicitly.
            "loft.events.dispatcher-enabled=false",
            // Cached full-app contexts must not reserve ten idle DB connections each (KI-008).
            "spring.datasource.hikari.minimum-idle=0",
            // Existing full-app tests exercise JDBC sessions, not Redis. RedisHealthIT covers the real dependency.
            "loft.redis.host=127.0.0.1",
            "loft.redis.port=1",
            "loft.redis.password=test-unused-placeholder",
            "management.health.redis.enabled=false",
            "management.endpoint.health.group.redis.include=readinessState",
            "spring.security.oauth2.client.registration.google.client-id=test-client-id",
            "spring.security.oauth2.client.registration.google.client-secret=test-client-secret",
            // No LiveKit by default: tokens are signed locally and the removal
            // on account delete fails fast against the closed port (counted, logged). VoiceLiveKitIT overrides the
            // URL with a real LiveKit container.
            "loft.voice.livekit.url=ws://127.0.0.1:9",
            "loft.voice.livekit.api-key=test-livekit-key",
            "loft.voice.livekit.api-secret=test-livekit-secret-for-integration-tests",
            // ... so every account delete logs that expected failure at WARN; keep it out of the test output (the
            // outcome is still counted, and VoiceLiveKitIT asserts the counter against a real LiveKit).
            "logging.level.com.jeeklee.loft.voice.infrastructure.external.livekit.LiveKitRoomAdmin=error"
        })
@Tag("integration")
@Import({TestContainersConfig.class, DatabaseCleaner.class, CommittedEventRecorder.class})
@ExtendWith(DatabaseCleaner.AfterEachExtension.class)
public @interface IntegrationTest {}
