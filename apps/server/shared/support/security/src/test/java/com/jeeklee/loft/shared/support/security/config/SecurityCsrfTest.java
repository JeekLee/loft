package com.jeeklee.loft.shared.support.security.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

import com.jeeklee.loft.shared.support.security.jwt.*;
import com.jeeklee.loft.shared.support.security.spi.SecurityErrorWriter;
import com.jeeklee.loft.shared.support.security.utils.CookieUtil;
import jakarta.servlet.http.Cookie;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.*;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.FilterChainProxy;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;

class SecurityCsrfTest {
    @Test
    void authenticatedRequestsPreserveCsrfSoConcurrentWritesKeepTheirToken() throws Exception {
        try (var context = new AnnotationConfigWebApplicationContext()) {
            context.setServletContext(new MockServletContext());
            context.register(TestConfig.class);
            context.refresh();
            var security = context.getBean(FilterChainProxy.class);
            // Both calls can have been prepared with the same cookie before either response arrives.
            for (String method : List.of("GET", "POST")) {
                var request = new MockHttpServletRequest(context.getServletContext(), method, "/api/me");
                request.setServletPath("/api/me");
                request.setCookies(new Cookie("LOFT_ACCESS", "access"), new Cookie("XSRF-TOKEN", "stable"));
                request.addHeader("X-XSRF-TOKEN", "stable");
                var response = new MockHttpServletResponse();
                var endpoint = new MockFilterChain();
                security.doFilter(request, response, endpoint);
                assertThat(endpoint.getRequest())
                        .as(method + " reaches the endpoint")
                        .isNotNull();
                assertThat(response.getHeaders("Set-Cookie"))
                        .as(method + " does not rotate CSRF")
                        .isEmpty();
            }
        }
    }

    @Configuration(proxyBeanMethods = false)
    @org.springframework.web.servlet.config.annotation.EnableWebMvc
    @EnableWebSecurity
    @Import(SecurityConfig.class)
    static class TestConfig {
        @Bean
        JwtResolver jwtResolver() {
            var resolver = mock(JwtResolver.class);
            when(resolver.resolve("access", TokenKind.ACCESS))
                    .thenReturn(new JwtPrincipal(
                            "user",
                            List.of(new SimpleGrantedAuthority("ROLE_USER")),
                            "family",
                            0,
                            Instant.now().plusSeconds(900),
                            TokenKind.ACCESS));
            return resolver;
        }

        @Bean
        CookieUtil cookieUtil() {
            return new CookieUtil(false);
        }

        @Bean
        AuthenticationEntryPoint authenticationEntryPoint() {
            return (request, response, failure) -> response.setStatus(401);
        }

        @Bean
        AccessDeniedHandler accessDeniedHandler() {
            return (request, response, failure) -> response.setStatus(403);
        }

        @Bean
        SecurityErrorWriter securityErrorWriter() {
            return mock(SecurityErrorWriter.class);
        }
    }
}
