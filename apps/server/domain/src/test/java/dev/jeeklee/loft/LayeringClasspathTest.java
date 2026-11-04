package dev.jeeklee.loft;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import org.junit.jupiter.api.Test;

class LayeringClasspathTest {

    @Test
    void domainClasspathHasNoSpringWebJpaOrJackson() {
        for (String cls : List.of(
                "org.springframework.web.bind.annotation.RestController",
                "jakarta.persistence.Entity",
                "com.fasterxml.jackson.annotation.JsonProperty",
                "org.springframework.boot.SpringApplication")) {
            assertThatThrownBy(() -> Class.forName(cls)).isInstanceOf(ClassNotFoundException.class);
        }
    }
}
