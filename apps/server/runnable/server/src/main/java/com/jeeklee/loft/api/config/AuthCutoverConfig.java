package com.jeeklee.loft.api.config;

import com.jeeklee.loft.shared.support.security.spi.SecurityChainCustomizer;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.net.URI;
import java.time.Clock;
import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.core.env.Environment;
import org.springframework.http.ResponseCookie;
import org.springframework.security.web.csrf.CsrfFilter;
import org.springframework.web.filter.OncePerRequestFilter;

@Configuration(proxyBeanMethods = false)
public class AuthCutoverConfig {
    @Bean
    com.jeeklee.loft.identity.api.auth.FamilyAuthAdmission familyAuthAdmission(AuthAdmissionLimiter limiter) {
        return family -> {
            int retry = limiter.acquireVerifiedFamily(java.util.UUID.fromString(family));
            if (retry > 0)
                throw com.jeeklee.loft.shared.exception.ExceptionCreator.tooManyRequests(
                        com.jeeklee.loft.shared.exception.CommonErrorCode.TOO_MANY_REQUESTS,
                        java.time.Duration.ofSeconds(retry));
        };
    }

    @Bean
    @org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(
            name = "server.forward-headers-strategy",
            havingValue = "framework")
    org.springframework.web.filter.ForwardedHeaderFilter forwardedHeaderFilter() {
        return new org.springframework.web.filter.ForwardedHeaderFilter();
    }

    @Bean
    @org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(
            name = "server.forward-headers-strategy",
            havingValue = "framework")
    FilterRegistrationBean<org.springframework.web.filter.ForwardedHeaderFilter> orderedForwardedHeaderFilter(
            org.springframework.web.filter.ForwardedHeaderFilter filter) {
        var registration = new FilterRegistrationBean<>(filter);
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE + 2);
        return registration;
    }

    @Bean
    AuthAdmissionLimiter authAdmissionLimiter(Clock clock, Environment environment) {
        Set<String> proxies = Arrays.stream(
                        environment.getProperty("LOFT_AUTH_TRUSTED_PROXIES", "").split(","))
                .map(String::strip)
                .filter(value -> !value.isEmpty())
                .collect(Collectors.toUnmodifiableSet());
        return new AuthAdmissionLimiter(clock, 16384, proxies);
    }

    @Bean
    FilterRegistrationBean<AuthAdmissionFilter> authAdmissionFilter(AuthAdmissionLimiter limiter) {
        var registration = new FilterRegistrationBean<>(new AuthAdmissionFilter(limiter));
        // Legacy-cookie expiry runs first; admission still sees the original peer before forwarding.
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE + 1);
        return registration;
    }

    @Bean
    FilterRegistrationBean<OncePerRequestFilter> legacySessionCookie(
            com.jeeklee.loft.shared.support.security.utils.CookieUtil cookies) {
        var registration = new FilterRegistrationBean<OncePerRequestFilter>(new OncePerRequestFilter() {
            @Override
            protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
                    throws IOException, ServletException {
                if (request.getCookies() != null
                        && Arrays.stream(request.getCookies())
                                .anyMatch(cookie -> cookie.getName().equals("LOFT_SESSION"))) {
                    response.addHeader(
                            "Set-Cookie",
                            ResponseCookie.from("LOFT_SESSION", "")
                                    .path("/")
                                    .httpOnly(true)
                                    .secure(cookies.name("ACCESS").startsWith("__Host-"))
                                    .sameSite("Lax")
                                    .maxAge(0)
                                    .build()
                                    .toString());
                }
                chain.doFilter(request, response);
            }
        });
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE);
        return registration;
    }

    @Bean
    public SecurityChainCustomizer authSameOrigin(
            com.jeeklee.loft.shared.support.security.spi.SecurityErrorWriter writer) {
        return http -> http.addFilterBefore(
                new OncePerRequestFilter() {
                    @Override
                    protected void doFilterInternal(
                            HttpServletRequest request, HttpServletResponse response, FilterChain chain)
                            throws IOException, ServletException {
                        if (request.getMethod().equals("POST")
                                && Set.of("/api/auth/refresh", "/api/logout")
                                        .contains(new org.springframework.web.util.UrlPathHelper()
                                                .getPathWithinApplication(request))) {
                            String source = request.getHeader("Origin");
                            if (source == null) source = request.getHeader("Referer");
                            if (!sameOrigin(source, request)) {
                                response.setHeader("Cache-Control", "no-store");
                                var code = com.jeeklee.loft.shared.exception.CommonErrorCode.FORBIDDEN;
                                writer.write(
                                        response,
                                        code,
                                        com.jeeklee.loft.shared.exception.ExceptionCreator.create(code));
                                return;
                            }
                        }
                        chain.doFilter(request, response);
                    }
                },
                CsrfFilter.class);
    }

    private static boolean sameOrigin(String source, HttpServletRequest request) {
        if (source == null) return false;
        try {
            URI uri = URI.create(source),
                    expected = URI.create(request.getRequestURL().toString());
            return uri.getUserInfo() == null
                    && uri.getHost() != null
                    && uri.getScheme().equalsIgnoreCase(expected.getScheme())
                    && uri.getHost().equalsIgnoreCase(expected.getHost())
                    && port(uri) == port(expected);
        } catch (IllegalArgumentException ignored) {
            return false;
        }
    }

    private static int port(URI uri) {
        return uri.getPort() >= 0 ? uri.getPort() : ("https".equalsIgnoreCase(uri.getScheme()) ? 443 : 80);
    }
}
