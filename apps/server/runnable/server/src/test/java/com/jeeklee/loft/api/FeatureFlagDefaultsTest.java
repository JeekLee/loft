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
 * Unfinished features stay dark in production (parallel rule 11, M4 ruling R18): {@code loft.features.*} is false in
 * {@code application.yml} (production has no profile) and on only in the dev and e2e profiles.
 */
class FeatureFlagDefaultsTest {

    @ParameterizedTest
    @CsvSource({"application.yml, false", "application-dev.yml, true", "application-e2e.yml, true"})
    void studiosAreOffInProductionAndOnInDevAndE2e(String file, boolean expected) throws IOException {
        List<PropertySource<?>> sources = new YamlPropertySourceLoader().load(file, new ClassPathResource(file));

        assertThat(sources).hasSize(1);
        assertThat(String.valueOf(sources.get(0).getProperty("loft.features.studios")))
                .isEqualTo(String.valueOf(expected));
    }
}
