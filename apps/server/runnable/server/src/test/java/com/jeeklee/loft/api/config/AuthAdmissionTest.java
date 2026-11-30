package com.jeeklee.loft.api.config;

import static org.assertj.core.api.Assertions.*;

import java.time.*;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class AuthAdmissionTest {
    @Test
    void composeCidrSeparatesRealClientsAndNeverTrustsAnOutsidePeersHeader() {
        var limiter = new AuthAdmissionLimiter(Clock.systemUTC(), 100, Set.of("172.30.80.0/24", "2001:db8:1234::/48"));
        assertThat(limiter.clientIp("172.30.80.7", "198.51.100.1")).isEqualTo("198.51.100.1");
        assertThat(limiter.clientIp("172.30.81.7", "198.51.100.1")).isEqualTo("172.30.81.7");
        assertThat(limiter.clientIp("2001:db8:1234::7", "198.51.100.1")).isEqualTo("198.51.100.1");
        for (int i = 0; i < 10; i++)
            assertThat(limiter.acquireIp(AuthAdmissionLimiter.Route.GOOGLE_START, "172.30.80.7", "198.51.100.1"))
                    .isZero();
        assertThat(limiter.acquireIp(AuthAdmissionLimiter.Route.GOOGLE_START, "172.30.80.7", "198.51.100.1"))
                .isPositive();
        assertThat(limiter.acquireIp(AuthAdmissionLimiter.Route.GOOGLE_START, "172.30.80.7", "198.51.100.2"))
                .isZero();
        for (int i = 0; i < 10; i++)
            assertThat(limiter.acquireIp(AuthAdmissionLimiter.Route.GOOGLE_START, "192.0.2.1", "198.51.100." + i))
                    .isZero();
        assertThat(limiter.acquireIp(AuthAdmissionLimiter.Route.GOOGLE_START, "192.0.2.1", "198.51.100.99"))
                .isPositive();
    }

    @Test
    @SuppressWarnings("unchecked")
    void productionServerIsOnlyOnThePinnedLoftBackendAndPublishesNoPort() throws Exception {
        var compose = (java.util.Map<String, Object>) new org.yaml.snakeyaml.Yaml()
                .load(java.nio.file.Files.readString(java.nio.file.Path.of(System.getProperty("loft.prodCompose"))));
        var services = (java.util.Map<String, java.util.Map<String, Object>>) compose.get("services");
        assertThat(services.get("server").get("networks")).isEqualTo(java.util.List.of("auth_backend"));
        assertThat(services.get("server")).doesNotContainKeys("ports", "network_mode");
        assertThat((java.util.Map<String, Object>) services.get("server").get("environment"))
                .containsEntry("LOFT_AUTH_TRUSTED_PROXIES", "172.30.80.10");
        assertThat(java.nio.file.Files.readString(java.nio.file.Path.of(System.getProperty("loft.prodCompose"))))
                .contains("subnet: 172.30.80.0/24", "ipv4_address: 172.30.80.10");
        var limiter = new AuthAdmissionLimiter(Clock.systemUTC(), 100, Set.of("172.30.80.10"));
        assertThat(limiter.clientIp("172.30.80.10", "198.51.100.1")).isEqualTo("198.51.100.1");
        assertThat(limiter.clientIp("172.30.80.1", "198.51.100.1")).isEqualTo("172.30.80.1");
    }

    @Test
    void legacyCookieExpiresBeforeRejectedAdmissionAndForwarding() throws Exception {
        var config = new AuthCutoverConfig();
        var legacy = config.legacySessionCookie(new com.jeeklee.loft.shared.support.security.utils.CookieUtil(true));
        var limiter = config.authAdmissionFilter(new AuthAdmissionLimiter(Clock.systemUTC(), 1, Set.of()));
        var forwarding =
                config.orderedForwardedHeaderFilter(new org.springframework.web.filter.ForwardedHeaderFilter());
        assertThat(legacy.getOrder()).isLessThan(limiter.getOrder());
        assertThat(limiter.getOrder()).isLessThan(forwarding.getOrder());
        var request = new MockHttpServletRequest("POST", "/api/auth/refresh");
        request.setCookies(new jakarta.servlet.http.Cookie("LOFT_SESSION", "ignored-legacy"));
        var response = new MockHttpServletResponse();
        legacy.getFilter().doFilter(request, response, (req, res) -> response.setStatus(429));
        assertThat(response.getStatus()).isEqualTo(429);
        assertThat(response.getCookie("LOFT_SESSION").getMaxAge()).isZero();
        assertThat(response.getCookie("LOFT_SESSION").getSecure()).isTrue();
        assertThat(response.getCookie("LOFT_SESSION").getPath()).isEqualTo("/");
    }

    @Test
    void ipv6BudgetUses64BitsAndNormalizesZonesAndMappedIpv4() {
        var limiter = new AuthAdmissionLimiter(Clock.systemUTC(), 10, Set.of());
        for (int i = 0; i < 10; i++)
            assertThat(limiter.acquireIp(
                            AuthAdmissionLimiter.Route.GOOGLE_START,
                            "2001:db8:1:2::" + Integer.toHexString(i + 1) + "%eth0",
                            ""))
                    .isZero();
        assertThat(limiter.acquireIp(AuthAdmissionLimiter.Route.GOOGLE_START, "2001:db8:1:2::ff", ""))
                .isPositive();
        assertThat(limiter.acquireIp(AuthAdmissionLimiter.Route.GOOGLE_CALLBACK, "2001:db8:1:2::ff", ""))
                .isZero();
        assertThat(limiter.clientIp("::ffff:192.0.2.1", "")).isEqualTo("192.0.2.1");
        assertThat(limiter.acquireIp(AuthAdmissionLimiter.Route.GOOGLE_START, "2001:db8:1:3::1", ""))
                .isZero();
    }

    @Test
    void encodedRoutesSpendTheSameBudgetAndRouteCapacityIsSeparate() throws Exception {
        var limiter = new AuthAdmissionLimiter(Clock.systemUTC(), 1, Set.of());
        var filter = new AuthAdmissionFilter(limiter);
        for (int i = 0; i < 11; i++) {
            var request = new MockHttpServletRequest("GET", "/oauth2/authorization/%67oogle");
            request.setRemoteAddr("192.0.2.1");
            var response = new MockHttpServletResponse();
            filter.doFilter(request, response, (req, res) -> {});
            assertThat(response.getStatus()).isEqualTo(i == 10 ? 429 : 200);
        }
        assertThat(limiter.acquireIp(AuthAdmissionLimiter.Route.REFRESH, "192.0.2.2", ""))
                .isZero();
    }

    static final class FakeClock extends Clock {
        Instant now = Instant.parse("2026-11-30T00:00:00Z");

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    @Test
    void budgetsHaveExactLimitsAndExpireWithoutDeniedCallsExtendingTtl() {
        FakeClock clock = new FakeClock();
        var limiter = new AuthAdmissionLimiter(clock, 10, Set.of());
        for (var route : AuthAdmissionLimiter.Route.values()) {
            int permits = switch (route) {
                case GOOGLE_START -> 10;
                case GOOGLE_CALLBACK -> 20;
                case REFRESH -> 60;
            };
            for (int i = 0; i < permits; i++)
                assertThat(limiter.acquireIp(route, "192.0.2.1", "")).isZero();
            assertThat(limiter.acquireIp(route, "192.0.2.1", "")).isEqualTo(60);
        }
        clock.now = clock.now.plusMillis(59999);
        assertThat(limiter.acquireIp(AuthAdmissionLimiter.Route.GOOGLE_START, "192.0.2.1", ""))
                .isEqualTo(1);
        clock.now = clock.now.plusMillis(1);
        assertThat(limiter.acquireIp(AuthAdmissionLimiter.Route.GOOGLE_START, "192.0.2.1", ""))
                .isZero();
    }

    @Test
    void fullMapRefusesNewKeysAndReclaimsExpiredKeys() {
        FakeClock clock = new FakeClock();
        var limiter = new AuthAdmissionLimiter(clock, 1, Set.of());
        assertThat(limiter.acquireIp(AuthAdmissionLimiter.Route.REFRESH, "192.0.2.1", ""))
                .isZero();
        assertThat(limiter.acquireIp(AuthAdmissionLimiter.Route.REFRESH, "192.0.2.2", ""))
                .isEqualTo(60);
        clock.now = clock.now.plusSeconds(60);
        assertThat(limiter.acquireIp(AuthAdmissionLimiter.Route.REFRESH, "192.0.2.2", ""))
                .isZero();
    }

    @Test
    void twoTabsAndBoundedRaceRecoveryFitBothBudgets() {
        var limiter = new AuthAdmissionLimiter(Clock.systemUTC(), 10, Set.of());
        UUID family = UUID.randomUUID();
        // Two tabs, each with the maximum initial + one 409 retry; not blocked.
        for (int tab = 0; tab < 2; tab++)
            for (int attempt = 0; attempt < 2; attempt++) {
                assertThat(limiter.acquireIp(AuthAdmissionLimiter.Route.REFRESH, "192.0.2.1", ""))
                        .isZero();
                assertThat(limiter.acquireVerifiedFamily(family)).isZero();
            }
        for (int i = 0; i < 6; i++)
            assertThat(limiter.acquireVerifiedFamily(family)).isZero();
        assertThat(limiter.acquireVerifiedFamily(family)).isEqualTo(60);
        assertThat(limiter.acquireVerifiedFamily(UUID.randomUUID())).isZero();
    }

    @Test
    void proxyHeadersOnlyCountBehindExplicitTrustedPeers() {
        var limiter = new AuthAdmissionLimiter(Clock.systemUTC(), 10, Set.of("10.0.0.1", "10.0.0.2"));
        assertThat(limiter.clientIp("192.0.2.1", "198.51.100.1")).isEqualTo("192.0.2.1");
        assertThat(limiter.clientIp("10.0.0.1", "198.51.100.1, 10.0.0.2")).isEqualTo("198.51.100.1");
        assertThat(limiter.clientIp("10.0.0.1", "forged, 192.0.2.5")).isEqualTo("192.0.2.5");
        assertThat(limiter.acquireIp(AuthAdmissionLimiter.Route.REFRESH, "10.0.0.1", "hostname"))
                .isEqualTo(60);
        assertThat(limiter.acquireIp(AuthAdmissionLimiter.Route.REFRESH, "10.0.0.1", "999.1.1.1"))
                .isEqualTo(60);
        assertThat(limiter.clientIp("::1", "")).isEqualTo("0:0:0:0:0:0:0:1");
    }

    @Test
    void unregisteredFilterWrites429RetryAfterWithoutCallingChain() throws Exception {
        var limiter = new AuthAdmissionLimiter(Clock.systemUTC(), 10, Set.of());
        var filter = new AuthAdmissionFilter(limiter);
        AtomicInteger calls = new AtomicInteger();
        for (int i = 0; i < 11; i++) {
            var request = new MockHttpServletRequest("GET", "/oauth2/authorization/google");
            request.setRemoteAddr("192.0.2.1");
            var response = new MockHttpServletResponse();
            filter.doFilter(request, response, (req, res) -> calls.incrementAndGet());
            if (i == 10) {
                assertThat(response.getStatus()).isEqualTo(429);
                assertThat(response.getHeader("Retry-After")).isEqualTo("60");
                assertThat(response.getContentAsString()).contains("COM-429");
            }
        }
        assertThat(calls).hasValue(10);
    }
}
