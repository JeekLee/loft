package dev.jeeklee.loft;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import org.junit.jupiter.api.Test;

/** The shared kernel is JDK + Lombok + JSpecify only: no Spring (not even spring-context), Jakarta/JPA or Jackson. */
class SharedKernelClasspathTest {

    @Test
    void classpathHasNoSpringJakartaOrJackson() {
        for (String cls : List.of(
                "org.springframework.stereotype.Service",
                "org.springframework.context.ApplicationContext",
                "org.springframework.transaction.annotation.Transactional",
                "org.springframework.boot.SpringApplication",
                "org.springframework.web.bind.annotation.RestController",
                "jakarta.persistence.Entity",
                "jakarta.validation.constraints.NotNull",
                "com.fasterxml.jackson.annotation.JsonProperty",
                "com.fasterxml.jackson.databind.ObjectMapper")) {
            assertThatThrownBy(() -> Class.forName(cls)).as(cls).isInstanceOf(ClassNotFoundException.class);
        }
    }
}
