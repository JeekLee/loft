package com.jeeklee.loft.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.util.List;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.PropertySource;
import org.springframework.core.io.ClassPathResource;

/**
 * Feature flag defaults (parallel rule 11, M4 ruling R18). M4 shipped studios: {@code loft.features.studios} is on in
 * {@code application.yml} (production has no profile) with the {@code LOFT_FEATURES_STUDIOS} escape hatch, like voice,
 * and on in the dev and e2e profiles. Voice ({@code loft.features.voice}) defaults to off in {@code application.yml} so a
 * bare jar without LiveKit settings starts; production turns it on through {@code compose.prod.yml} (M3 ruling R24).
 */
class FeatureFlagDefaultsTest {

    @ParameterizedTest
    @CsvSource({
        "application.yml, ${LOFT_FEATURES_STUDIOS:true}",
        "application-dev.yml, true",
        "application-e2e.yml, true"
    })
    void studiosAreOnInProductionWithAnEnvEscapeHatchAndOnInDevAndE2e(String file, String expected) throws IOException {
        assertThat(property(file, "loft.features.studios")).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource({"application.yml, ${LOFT_FEATURES_VOICE:false}"})
    void voiceDefaultsToOffWithoutCompose(String file, String expected) throws IOException {
        assertThat(property(file, "loft.features.voice")).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource({
        "application.yml, ${LOFT_FEATURES_PLAYBACK:true}",
        "application-dev.yml, true",
        "application-e2e.yml, true"
    })
    void playbackIsOnInProductionWithAnEscapeHatchAndOnInDevAndE2e(String file, String expected) throws IOException {
        assertThat(property(file, "loft.features.playback")).isEqualTo(expected);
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

    @ParameterizedTest
    @CsvSource({
        "application.yml, ${LOFT_FEATURES_FRIENDS:true}",
        "application-dev.yml, true",
        "application-e2e.yml, true"
    })
    void friendsAreOnInProductionWithAnEscapeHatchAndOnInDevAndE2e(String file, String expected) throws IOException {
        assertThat(property(file, "loft.features.friends")).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource({
        "application.yml, ${LOFT_FEATURES_STUDIO_PLAYLIST:true}",
        "application-dev.yml, true",
        "application-e2e.yml, true"
    })
    void studioPlaylistIsOnInProductionWithAnEscapeHatchAndOnInDevAndE2e(String file, String expected)
            throws IOException {
        assertThat(property(file, "loft.features.studio-playlist")).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource({
        "application.yml, ${LOFT_FEATURES_STUDIO_DESIGNS:true}",
        "application-dev.yml, true",
        "application-e2e.yml, true"
    })
    void studioDesignsIsOnInProductionWithAnEscapeHatchAndOnInDevAndE2e(String file, String expected)
            throws IOException {
        assertThat(property(file, "loft.features.studio-designs")).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource({
        "application.yml, ${LOFT_FEATURES_STUDIO_NOTICES:true}",
        "application-dev.yml, true",
        "application-e2e.yml, true"
    })
    void studioNoticesIsOnInProductionWithAnEscapeHatchAndOnInDevAndE2e(String file, String expected)
            throws IOException {
        assertThat(property(file, "loft.features.studio-notices")).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource({
        "application.yml, ${LOFT_FEATURES_NOTIFICATIONS:true}",
        "application-dev.yml, true",
        "application-e2e.yml, true"
    })
    void notificationsAreOnInProductionWithAnEscapeHatchAndEnabledForDevelopment(String file, String expected)
            throws IOException {
        assertThat(property(file, "loft.features.notifications")).isEqualTo(expected);
    }

    private static String property(String file, String name) throws IOException {
        List<PropertySource<?>> sources = new YamlPropertySourceLoader().load(file, new ClassPathResource(file));
        assertThat(sources).hasSize(1);
        return String.valueOf(sources.get(0).getProperty(name));
    }
}
