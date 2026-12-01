package com.jeeklee.loft.api;

import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.support.IntegrationTest;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.Map;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

@IntegrationTest
class HealthIT {

    @Autowired
    TestRestTemplate rest;

    @Autowired
    DataSource dataSource;

    @Test
    void aggregateReportsTheExplicitlyDisabledDispatcherAndLivenessIsUp() {
        ResponseEntity<Map<String, Object>> response =
                rest.exchange("/actuator/health", HttpMethod.GET, null, new ParameterizedTypeReference<>() {});

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).containsEntry("status", "UNKNOWN");
        assertThat(rest.getForObject("/actuator/health/liveness", Map.class)).containsEntry("status", "UP");
    }

    @Test
    void onlyHealthIsPublicOutsideDevProfile() {
        // Exposure keeps them unregistered (health only) and the security chain denies /actuator/** except health
        // outside dev, so even a widened exposure would not make them public.
        for (String endpoint : new String[] {"/actuator/env", "/actuator/metrics", "/actuator/info"}) {
            assertThat(rest.getForEntity(endpoint, String.class).getStatusCode())
                    .as(endpoint)
                    .isEqualTo(HttpStatus.UNAUTHORIZED);
        }
        assertThat(rest.getForEntity("/actuator/health/liveness", String.class).getStatusCode())
                .as("health groups stay public")
                .isNotEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void storageGroupIsPublicStatusOnlyAndLocalIsUp() {
        ResponseEntity<Map<String, Object>> response =
                rest.exchange("/actuator/health/storage", HttpMethod.GET, null, new ParameterizedTypeReference<>() {});
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).containsExactlyEntriesOf(Map.of("status", "UP"));
    }

    @Test
    void flywayApplied() throws Exception {
        try (Connection connection = dataSource.getConnection();
                PreparedStatement statement = connection.prepareStatement(
                        "select count(*) from loft.flyway_schema_history where version = ? and success")) {
            statement.setString(1, "1");
            try (ResultSet rs = statement.executeQuery()) {
                rs.next();
                assertThat(rs.getInt(1)).isEqualTo(1);
            }
        }
    }
}
