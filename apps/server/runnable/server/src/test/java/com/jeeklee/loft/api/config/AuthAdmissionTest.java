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
