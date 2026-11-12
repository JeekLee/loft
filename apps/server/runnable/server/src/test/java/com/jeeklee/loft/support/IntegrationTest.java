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
            // Cached full-app contexts must not reserve ten idle DB connections each (KI-008).
            "spring.datasource.hikari.minimum-idle=0",
            "spring.security.oauth2.client.registration.google.client-id=test-client-id",
            "spring.security.oauth2.client.registration.google.client-secret=test-client-secret",
            // Voice on (Ruling R17: on in tests). No LiveKit by default: tokens are signed locally and the removal
            // on account delete fails fast against the closed port (counted, logged). VoiceLiveKitIT overrides the
            // URL with a real LiveKit container.
            "loft.features.voice=true",
            // M5 playback on (ruling R16: on in tests).
            "loft.features.playback=true",
            "loft.features.bag-library=true",
            "loft.features.friends=true",
            "loft.features.notifications=true",
            "loft.features.studio-playlist=true",
            "loft.features.studio-designs=true",
            "loft.features.studio-notices=true",
            "loft.features.perform=true",
            "loft.voice.livekit.url=ws://127.0.0.1:9",
            "loft.voice.livekit.api-key=test-livekit-key",
            "loft.voice.livekit.api-secret=test-livekit-secret-for-integration-tests",
            // ... so every account delete logs that expected failure at WARN; keep it out of the test output (the
            // outcome is still counted, and VoiceLiveKitIT asserts the counter against a real LiveKit).
            "logging.level.com.jeeklee.loft.voice.infrastructure.livekit.LiveKitRoomAdmin=error"
        })
@Tag("integration")
@Import({TestContainersConfig.class, DatabaseCleaner.class, CommittedEventRecorder.class})
@ExtendWith(DatabaseCleaner.AfterEachExtension.class)
public @interface IntegrationTest {}
