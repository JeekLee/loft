package com.jeeklee.loft.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.util.List;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.PropertySource;
import org.springframework.core.io.ClassPathResource;

/** Defaults for the retained LiveKit-dependent switches and the M22 messages flag. */
class FeatureFlagDefaultsTest {

    @ParameterizedTest
    @CsvSource({"application.yml, ${LOFT_FEATURES_VOICE:false}"})
    void voiceDefaultsToOffWithoutCompose(String file, String expected) throws IOException {
        assertThat(property(file, "loft.features.voice")).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource({
        "application.yml, ${LOFT_FEATURES_PERFORM:false}",
        "application-dev.yml, true",
        "application-e2e.yml, true"
    })
    void performIsDarkInProductionAndOnInDevelopment(String file, String expected) throws IOException {
        assertThat(property(file, "loft.features.perform")).isEqualTo(expected);
    }

    /** M22 ruling R4: dark in production until LAUNCH, on in development and e2e. */
    @ParameterizedTest
    @CsvSource({
        "application.yml, ${LOFT_FEATURES_MESSAGES:false}",
        "application-dev.yml, true",
        "application-e2e.yml, true"
    })
    void messagesAreDarkInProductionAndOnInDevelopment(String file, String expected) throws IOException {
        assertThat(property(file, "loft.features.messages")).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource({
        "application.yml, ${LOFT_FEATURES_STUDIO_NEON:false}",
        "application-dev.yml, true",
        "application-e2e.yml, true"
    })
    void studioNeonIsDarkInProductionAndOnInDevelopment(String file, String expected) throws IOException {
        assertThat(property(file, "loft.features.studio-neon")).isEqualTo(expected);
    }

    private static String property(String file, String name) throws IOException {
        List<PropertySource<?>> sources = new YamlPropertySourceLoader().load(file, new ClassPathResource(file));
        assertThat(sources).hasSize(1);
        return String.valueOf(sources.get(0).getProperty(name));
    }
}
