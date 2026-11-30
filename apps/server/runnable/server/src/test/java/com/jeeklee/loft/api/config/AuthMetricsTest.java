package com.jeeklee.loft.api.config;

import static org.assertj.core.api.Assertions.*;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Duration;
import java.util.Set;
import org.junit.jupiter.api.Test;

class AuthMetricsTest {
    @Test
    void everyFixedResultHasCounterAndDurationWithoutSensitiveLabels() {
        var registry = new SimpleMeterRegistry();
        var metrics = new AuthMetrics(registry);
        for (var result : AuthMetrics.RefreshResult.values()) metrics.refresh(result, Duration.ofMillis(20));
        for (var kind : AuthMetrics.Kind.values()) {
            for (var result : AuthMetrics.IssueResult.values()) metrics.issue(kind, result, Duration.ofMillis(20));
        }
        for (var result : AuthMetrics.RevokeResult.values()) metrics.revoke(result, Duration.ofMillis(20));
        for (var result : AuthMetrics.OauthResult.values()) metrics.oauth(result, Duration.ofMillis(20));
        for (var kind : AuthMetrics.Kind.values()) {
            for (var result : AuthMetrics.JwtResult.values()) metrics.jwt(kind, result, Duration.ofMillis(20));
        }
        for (var result : AuthMetrics.WsCloseResult.values()) metrics.wsClose(result);
        for (var result : AuthMetrics.WsReconnectResult.values()) metrics.wsReconnect(result, Duration.ofMillis(20));
        for (var result : AuthMetrics.CleanupRetryResult.values()) metrics.cleanupRetry(result);
        Set<String> allowed = Set.of("kind", "result", "reason");
        assertThat(registry.getMeters()).hasSize(93);
        assertThat(registry.getMeters().stream()
                        .map(meter -> meter.getId().getName())
                        .distinct())
                .hasSize(14);
        registry.getMeters().forEach(meter -> {
            assertThat(meter.getId().getName()).startsWith("auth_");
            meter.getId().getTags().forEach(tag -> assertThat(allowed).contains(tag.getKey()));
        });
        assertThat(registry.get("auth_refresh_total")
                        .tag("result", "dependency_error")
                        .counter()
                        .count())
                .isEqualTo(1);
        assertThat(registry.get("auth_refresh_duration_seconds")
                        .tag("result", "ok")
                        .timer()
                        .count())
                .isEqualTo(1);
        assertThat(registry.get("auth_ws_close_total")
                        .tag("reason", "expired")
                        .counter()
                        .count())
                .isEqualTo(1);
        assertThat(AuthMetrics.class.getAnnotations()).isEmpty();
        assertThat(AuthAdmissionFilter.class.getAnnotations()).isEmpty();
    }
}
