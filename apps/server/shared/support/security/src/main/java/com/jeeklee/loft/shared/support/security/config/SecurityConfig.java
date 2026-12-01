package com.jeeklee.loft.shared.support.security.config;

import com.jeeklee.loft.shared.support.security.filter.SecurityExceptionHandlerFilter;
import com.jeeklee.loft.shared.support.security.spi.*;
import java.util.List;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.authentication.session.NullAuthenticatedSessionStrategy;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;
import org.springframework.security.web.savedrequest.NullRequestCache;

/** Stateless HTTP security: verified claims decide access; identity contributes login wiring. */
@Configuration(proxyBeanMethods = false)
@org.springframework.context.annotation.Import(SecuritySupportConfig.class)
public class SecurityConfig {
    @Bean
    SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            AuthenticationEntryPoint entryPoint,
            AccessDeniedHandler accessDeniedHandler,
            com.jeeklee.loft.shared.support.security.jwt.JwtResolver jwtResolver,
            com.jeeklee.loft.shared.support.security.utils.CookieUtil cookies,
            CsrfTokenRepository csrfTokens,
            Environment environment,
            SecurityErrorWriter securityErrorWriter,
            List<SecurityExceptionObserver> securityExceptionObservers,
            List<SecurityChainCustomizer> securityChainCustomizers)
            throws Exception {
        boolean dev = environment.acceptsProfiles(Profiles.of("dev"));
        boolean devLogin = environment.acceptsProfiles(Profiles.of("dev", "e2e"));
        CsrfTokenRequestAttributeHandler csrfHandler = new CsrfTokenRequestAttributeHandler();
        // null attribute name = load the (deferred) token on every request, which writes the cookie (R6).
        csrfHandler.setCsrfRequestAttributeName(null);

        http.authorizeHttpRequests(authorize -> {
                    authorize
                            .requestMatchers("/actuator/health", "/actuator/health/**", "/error")
                            .permitAll()
                            .requestMatchers(
                                    HttpMethod.GET, "/oauth2/authorization/google", "/login/oauth2/code/google")
                            .permitAll();
                    if (dev) {
                        // info/metrics for local development (application-dev.yml exposure).
                        authorize.requestMatchers("/actuator/**").permitAll();
                        // API description + Swagger UI (springdoc is enabled only under dev). Elsewhere these
                        // paths need a login like any other, so turning springdoc on by mistake publishes nothing.
                        authorize
                                .requestMatchers(
                                        "/v3/api-docs",
                                        "/v3/api-docs/**",
                                        "/v3/api-docs.yaml",
                                        "/swagger-ui.html",
                                        "/swagger-ui/**")
                                .permitAll();
                    } else {
                        // Closed even if the exposure is ever widened; nginx also hides /actuator.
                        authorize.requestMatchers("/actuator/**").denyAll();
                    }
                    if (devLogin) {
                        // Only where DevLoginController exists; elsewhere a stray bean stays unreachable anonymously.
                        authorize
                                .requestMatchers(HttpMethod.POST, "/api/dev/login")
                                .permitAll();
                    }
                    // The local object store's signed read URLs (M5 upload, loft.storage.kind=local): authorised by the
                    // URL's HMAC signature alone, since an <audio> element fetches them.
                    authorize
                            .requestMatchers(HttpMethod.GET, "/api/storage/local/**")
                            .permitAll();
                    authorize
                            .requestMatchers(HttpMethod.GET, "/api/auth/csrf")
                            .permitAll()
                            .requestMatchers(HttpMethod.POST, "/api/auth/refresh", "/api/logout")
                            .permitAll()
                            .requestMatchers(HttpMethod.GET, "/api/me")
                            .hasAnyAuthority("ROLE_USER", "ROLE_TEMP")
                            .requestMatchers(HttpMethod.PUT, "/api/me/nickname", "/api/me/avatar")
                            .hasAnyAuthority("ROLE_USER", "ROLE_TEMP")
                            .anyRequest()
                            .hasAuthority("ROLE_USER");
                })
                .csrf(csrf -> csrf.csrfTokenRepository(csrfTokens)
                        .csrfTokenRequestHandler(csrfHandler)
                        // JWT authentication is rebuilt on every request, not a new login. Rotating here
                        // races concurrent requests; login/logout handlers explicitly regenerate CSRF.
                        .sessionAuthenticationStrategy(new NullAuthenticatedSessionStrategy()))
                .requestCache(cache -> cache.requestCache(new NullRequestCache()))
                .exceptionHandling(exceptions ->
                        exceptions.authenticationEntryPoint(entryPoint).accessDeniedHandler(accessDeniedHandler))
                .logout(logout -> logout.disable())
                .sessionManagement(session -> session.sessionCreationPolicy(
                        org.springframework.security.config.http.SessionCreationPolicy.STATELESS))
                .securityContext(context -> context.securityContextRepository(
                        new org.springframework.security.web.context.NullSecurityContextRepository()))
                .addFilterBefore(
                        new com.jeeklee.loft.shared.support.security.filter.JwtAuthenticationFilter(
                                jwtResolver, cookies, request -> {
                                    String route = request.getMethod() + " "
                                            + new org.springframework.web.util.UrlPathHelper()
                                                    .getPathWithinApplication(request);
                                    return java.util.Set.of(
                                                            "GET /oauth2/authorization/google",
                                                            "GET /login/oauth2/code/google",
                                                            "GET /api/auth/csrf",
                                                            "POST /api/auth/refresh",
                                                            "POST /api/logout")
                                                    .contains(route)
                                            || (devLogin && route.equals("POST /api/dev/login"))
                                            || request.getServletPath().equals("/error")
                                            || request.getServletPath().startsWith("/actuator/")
                                            || (request.getMethod().equals("GET")
                                                    && request.getServletPath().startsWith("/api/storage/local/"))
                                            || (dev
                                                    && (request.getServletPath().startsWith("/v3/api-docs")
                                                            || request.getServletPath()
                                                                    .startsWith("/swagger-ui")));
                                }),
                        org.springframework.security.web.csrf.CsrfFilter.class)
                .addFilterBefore(
                        new SecurityExceptionHandlerFilter(securityErrorWriter, securityExceptionObservers),
                        org.springframework.security.web.context.SecurityContextHolderFilter.class);
        for (SecurityChainCustomizer customizer : securityChainCustomizers) customizer.customize(http);
        return http.build();
    }
}
