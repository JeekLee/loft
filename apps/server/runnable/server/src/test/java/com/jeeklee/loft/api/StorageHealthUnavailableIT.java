package com.jeeklee.loft.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import com.jeeklee.loft.support.IntegrationTest;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.actuate.health.Health;
import org.springframework.boot.actuate.health.HealthIndicator;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

@IntegrationTest
class StorageHealthUnavailableIT {
    @Autowired
    TestRestTemplate rest;

    @MockitoBean(name = "storageHealthIndicator")
    HealthIndicator storage;

    @Test
    void failedStorageIsStatusOnlyAndNeverTakesLivenessDown() {
        when(storage.getHealth(false))
                .thenReturn(
                        Health.down().withDetail("private-bucket", "not-public").build());
        var response = rest.exchange(
                "/actuator/health/storage",
                HttpMethod.GET,
                null,
                new ParameterizedTypeReference<Map<String, Object>>() {});
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(response.getBody()).containsExactlyEntriesOf(Map.of("status", "DOWN"));
        assertThat(rest.getForEntity("/actuator/health/liveness", String.class).getStatusCode())
                .isEqualTo(HttpStatus.OK);
    }
}
