package com.jeeklee.loft.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Path;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.actuate.autoconfigure.availability.AvailabilityProbesAutoConfiguration;
import org.springframework.boot.actuate.autoconfigure.endpoint.EndpointAutoConfiguration;
import org.springframework.boot.actuate.autoconfigure.endpoint.web.WebEndpointAutoConfiguration;
import org.springframework.boot.actuate.autoconfigure.health.HealthEndpointAutoConfiguration;
import org.springframework.boot.actuate.autoconfigure.web.server.ManagementContextAutoConfiguration;
import org.springframework.boot.actuate.health.Health;
import org.springframework.boot.actuate.health.HealthEndpointGroups;
import org.springframework.boot.actuate.health.HealthIndicator;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.autoconfigure.availability.ApplicationAvailabilityAutoConfiguration;
import org.springframework.boot.autoconfigure.http.HttpMessageConvertersAutoConfiguration;
import org.springframework.boot.autoconfigure.jackson.JacksonAutoConfiguration;
import org.springframework.boot.autoconfigure.web.servlet.DispatcherServletAutoConfiguration;
import org.springframework.boot.autoconfigure.web.servlet.ServletWebServerFactoryAutoConfiguration;
import org.springframework.boot.autoconfigure.web.servlet.WebMvcAutoConfiguration;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.web.servlet.context.ServletWebServerApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.env.SystemEnvironmentPropertySource;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.FileSystemResource;

/** R45: retained compose must expose liveness even when rollback boots the actual pre-fix configuration. */
class RollbackHealthCompatibilityTest {
    @Test
    void preFixApplicationWithComposeEnvironmentServesLivenessWithoutStorage() throws Exception {
        Path compose = Path.of(System.getProperty("loft.prodCompose"));
        Process snapshot = new ProcessBuilder(
                        "git", "show", "5887beae:apps/server/runnable/server/src/main/resources/application.yml")
                .directory(compose.getParent().getParent().toFile())
                .start();
        byte[] preFixYaml = snapshot.getInputStream().readAllBytes();
        assertThat(snapshot.waitFor()).isZero();
        var yaml = new YamlPropertySourceLoader();
        var environment = new StandardEnvironment();
        environment.getPropertySources().remove(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME);
        environment.getPropertySources().remove(StandardEnvironment.SYSTEM_PROPERTIES_PROPERTY_SOURCE_NAME);
        environment
                .getPropertySources()
                .addFirst(new MapPropertySource(
                        "test-bootstrap",
                        Map.of(
                                "spring.config.name",
                                "rollback-health-compatibility-no-current-config",
                                "server.port",
                                "0",
                                "spring.main.banner-mode",
                                "off")));
        var composeProperties =
                yaml.load("compose", new FileSystemResource(compose)).getFirst();
        Map<String, Object> composeEnv = new HashMap<>();
        String probes = "MANAGEMENT_ENDPOINT_HEALTH_PROBES_ENABLED";
        Object value = composeProperties.getProperty("services.server.environment." + probes);
        if (value != null) {
            composeEnv.put(probes, value);
        }
        environment
                .getPropertySources()
                .addLast(new SystemEnvironmentPropertySource("retained-compose-env", composeEnv));
        for (var source : yaml.load("pre-fix-5887beae", new ByteArrayResource(preFixYaml))) {
            environment.getPropertySources().addLast(source);
        }
        // This fixture must not accidentally load the new application.yml and mask a rollback regression.
        assertThat(environment.getProperty("management.endpoint.health.group.liveness.include"))
                .isNull();
        try (var context = (ServletWebServerApplicationContext) new SpringApplicationBuilder(PreFixHealthConfig.class)
                .web(WebApplicationType.SERVLET)
                .environment(environment)
                .run()) {
            assertThat(context.getEnvironment().getProperty("management.endpoint.health.group.liveness.include"))
                    .isNull();
            assertThat(context.getBean(HealthEndpointGroups.class).get("storage"))
                    .isNull();
            int port = context.getWebServer().getPort();
            try (HttpClient http = HttpClient.newHttpClient()) {
                var response = http.send(
                        HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/actuator/health/liveness"))
                                .timeout(Duration.ofSeconds(5))
                                .GET()
                                .build(),
                        HttpResponse.BodyHandlers.ofString());
                assertThat(response.statusCode()).isEqualTo(200);
                assertThat(response.body()).isEqualTo("{\"status\":\"UP\"}");
            }
            var liveness = context.getBean(HealthEndpointGroups.class).get("liveness");
            assertThat(liveness).isNotNull();
            assertThat(liveness.isMember("livenessState")).isTrue();
            assertThat(liveness.isMember("storage")).isFalse();
            assertThat(context.getBean(AtomicInteger.class).get()).isZero();
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    @ImportAutoConfiguration({
        ServletWebServerFactoryAutoConfiguration.class,
        DispatcherServletAutoConfiguration.class,
        WebMvcAutoConfiguration.class,
        HttpMessageConvertersAutoConfiguration.class,
        JacksonAutoConfiguration.class,
        EndpointAutoConfiguration.class,
        WebEndpointAutoConfiguration.class,
        HealthEndpointAutoConfiguration.class,
        AvailabilityProbesAutoConfiguration.class,
        ApplicationAvailabilityAutoConfiguration.class,
        ManagementContextAutoConfiguration.class
    })
    static class PreFixHealthConfig {
        @Bean
        AtomicInteger storageCalls() {
            return new AtomicInteger();
        }

        @Bean
        HealthIndicator storageHealthIndicator(AtomicInteger calls) {
            return () -> {
                calls.incrementAndGet();
                return Health.down().build();
            };
        }
    }
}
