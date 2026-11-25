package com.jeeklee.loft.identity.api.security;

import com.jeeklee.loft.identity.api.config.AdminBootstrapProperties;
import com.jeeklee.loft.identity.api.session.SessionLogout;
import com.jeeklee.loft.identity.api.session.SessionLogoutListener;
import com.jeeklee.loft.identity.application.repository.UserRepository;
import com.jeeklee.loft.identity.application.service.GoogleLoginService;
import java.time.Duration;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserService;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import org.springframework.security.web.authentication.logout.HttpStatusReturningLogoutSuccessHandler;
import org.springframework.security.web.authentication.logout.LogoutHandler;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;
import org.springframework.security.web.savedrequest.NullRequestCache;

/**
 * The one security filter chain (M1 identity, ADR-0009 {@code docs/adr/0009-identity-sessions-and-login.md}).
 *
 * <ul>
 *   <li>Public: {@code /actuator/health/**}, the OAuth2 endpoints {@code /oauth2/**}, {@code /login/oauth2/**},
 *       {@code /error}; under {@code dev} also the rest of {@code /actuator/**} (denied otherwise); under {@code
 *       dev}/{@code e2e} also {@code POST /api/dev/login}; {@code GET /api/storage/local/**} (signed upload reads, M5). Everything else, {@code /api/**} and {@code /ws}
 *       included, needs a login; under {@code dev} the springdoc paths ({@code /v3/api-docs}, {@code
 *       /swagger-ui}) are public too (springdoc is off elsewhere). SPA screens are static files
 *       served by nginx and are guarded client-side (R8).
 *   <li>Unauthenticated → {@code 401 COM-401} JSON, never a redirect; denied → {@code 403 COM-403} (CSRF
 *       included). No request cache: an anonymous 401 creates no session.
 *   <li>Google OIDC login ({@code /oauth2/authorization/google} → {@code /login/oauth2/code/google}) maps to a
 *       Loft account ({@link LoftOidcUserService}); success → {@code /onboarding} or {@code /}, failure → {@code
 *       /login?error[=code]} (relative redirects: {@code server.tomcat.use-relative-redirects}). The anonymous
 *       session holding the OAuth2 state lives 10 minutes ({@link ShortLivedAuthorizationRequestRepository}); a
 *       successful login restores {@code spring.session.timeout}.
 *   <li>CSRF: double-submit cookie {@code XSRF-TOKEN} (readable by JS, SameSite=Lax) + header {@code
 *       X-XSRF-TOKEN} on every unsafe method. The token is loaded eagerly, so every response carries the cookie
 *       (R6) and the SPA's first POST works.
 *   <li>{@code POST /api/logout} → 204 through {@link SessionLogout} (R2), the same steps {@code DELETE /api/me}
 *       runs.
 *   <li>{@code /api/admin/**}: the session's {@code ROLE_ADMIN} and the stored role must both say admin
 *       ({@code @RequireAuthority}, KI-005); otherwise 403 {@code COM-403}.
 *   <li>{@link OnboardingGuardFilter} after authorization: account must still exist; onboarding gate (IDN-004).
 * </ul>
 *
 * Session cookie attributes ({@code LOFT_SESSION}, HttpOnly, SameSite=Lax, Secure outside dev/e2e) come from
 * {@code server.servlet.session.cookie.*}.
 */
@Configuration(proxyBeanMethods = false)
@org.springframework.context.annotation.Import({
    com.jeeklee.loft.shared.support.security.config.SecuritySupportConfig.class,
    IdentityAuthorityVerifier.class
})
@EnableConfigurationProperties(AdminBootstrapProperties.class)
public class SecurityConfig {

    @Bean
    SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            AuthenticationEntryPoint entryPoint,
            AccessDeniedHandler accessDeniedHandler,
            UserRepository users,
            com.jeeklee.loft.shared.support.security.handler.AuthorityChecks authorityChecks,
            GoogleLoginService logins,
            AdminBootstrapProperties bootstrap,
            CsrfTokenRepository csrfTokens,
            SessionLogout sessionLogout,
            Environment environment,
            @Value("${spring.session.timeout:30d}") Duration sessionTimeout)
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
                            .requestMatchers("/oauth2/**", "/login/oauth2/**")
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
                    // Admin screens (M4 studio-api, M3 moderation): session ROLE_ADMIN and the stored role (KI-005).
                    authorize.requestMatchers("/api/admin/**").access((authentication, context) -> {
                        try {
                            authorityChecks.require(
                                    authentication.get(),
                                    com.jeeklee.loft.shared.support.security.enums.Authority.ADMIN);
                            return new org.springframework.security.authorization.AuthorizationDecision(true);
                        } catch (org.springframework.security.core.AuthenticationException
                                | org.springframework.security.access.AccessDeniedException denied) {
                            return new org.springframework.security.authorization.AuthorizationDecision(false);
                        }
                    });
                    authorize.anyRequest().authenticated();
                })
                .csrf(csrf -> csrf.csrfTokenRepository(csrfTokens).csrfTokenRequestHandler(csrfHandler))
                .requestCache(cache -> cache.requestCache(new NullRequestCache()))
                .exceptionHandling(exceptions ->
                        exceptions.authenticationEntryPoint(entryPoint).accessDeniedHandler(accessDeniedHandler))
                .oauth2Login(login -> login.loginPage("/login")
                        .authorizationEndpoint(endpoint ->
                                endpoint.authorizationRequestRepository(new ShortLivedAuthorizationRequestRepository()))
                        .userInfoEndpoint(userInfo -> userInfo.oidcUserService(
                                new LoftOidcUserService(new OidcUserService(), logins, bootstrap)))
                        .authorizedClientRepository(new DiscardingAuthorizedClientRepository())
                        .successHandler(new LoginSuccessHandler(users, sessionTimeout))
                        .failureHandler(new LoginFailureHandler()))
                .logout(logout -> logout.logoutUrl("/api/logout")
                        .logoutSuccessHandler(new HttpStatusReturningLogoutSuccessHandler(HttpStatus.NO_CONTENT))
                        // The same steps as DELETE /api/me (SessionLogout); the configurer's own defaults repeat
                        // some of them, which is harmless.
                        .addLogoutHandler(sessionLogout)
                        .invalidateHttpSession(true)
                        .clearAuthentication(true))
                .addFilterAfter(
                        new OnboardingGuardFilter(users, entryPoint, accessDeniedHandler), AuthorizationFilter.class);
        return http.build();
    }

    @Bean
    SessionLogout sessionLogout(
            CsrfTokenRepository csrfTokens,
            ObjectProvider<LogoutHandler> extraLogoutHandlers,
            ObjectProvider<SessionLogoutListener> logoutListeners,
            @Value("${server.servlet.session.cookie.name:LOFT_SESSION}") String sessionCookieName) {
        return new SessionLogout(
                new org.springframework.security.web.csrf.CsrfLogoutHandler(csrfTokens),
                extraLogoutHandlers,
                logoutListeners,
                new org.springframework.security.web.authentication.logout.CookieClearingLogoutHandler(
                        sessionCookieName));
    }
}
