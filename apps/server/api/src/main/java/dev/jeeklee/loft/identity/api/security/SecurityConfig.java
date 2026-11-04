package dev.jeeklee.loft.identity.api.security;

import dev.jeeklee.loft.identity.application.repository.UserRepository;
import dev.jeeklee.loft.identity.application.service.GoogleLoginService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserService;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import org.springframework.security.web.authentication.logout.HttpStatusReturningLogoutSuccessHandler;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;
import org.springframework.security.web.savedrequest.NullRequestCache;

/**
 * The one security filter chain (M1 identity, ADR-0009 to come in U8).
 *
 * <ul>
 *   <li>Public: {@code /actuator/**} (exposure decides what exists: {@code health} only outside {@code dev}),
 *       the OAuth2 endpoints {@code /oauth2/**}, {@code /login/oauth2/**}, {@code POST /api/dev/login} (the
 *       controller exists only under the {@code dev}/{@code e2e} profiles; 404 otherwise) and {@code /error}.
 *       Everything else, {@code /api/**} and {@code /ws} included, needs a login. SPA screens are static files
 *       served by nginx and are guarded client-side (R8).
 *   <li>Unauthenticated → {@code 401 COM-401} JSON, never a redirect; denied → {@code 403 COM-403} (CSRF
 *       included). No request cache: an anonymous 401 creates no session.
 *   <li>Google OIDC login ({@code /oauth2/authorization/google} → {@code /login/oauth2/code/google}) maps to a
 *       Loft account ({@link LoftOidcUserService}); success → {@code /onboarding} or {@code /}, failure → {@code
 *       /login?error[=code]}.
 *   <li>CSRF: double-submit cookie {@code XSRF-TOKEN} (readable by JS, SameSite=Lax) + header {@code
 *       X-XSRF-TOKEN} on every unsafe method. The token is loaded eagerly, so every response carries the cookie
 *       (R6) and the SPA's first POST works.
 *   <li>{@code POST /api/logout} → 204, session invalidated, session cookie cleared (R2).
 *   <li>{@link OnboardingGuardFilter} after authorization: account must still exist; onboarding gate (IDN-004).
 * </ul>
 *
 * Session cookie attributes ({@code LOFT_SESSION}, HttpOnly, SameSite=Lax, Secure outside dev/e2e) come from
 * {@code server.servlet.session.cookie.*}.
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(AdminBootstrapProperties.class)
public class SecurityConfig {

    @Bean
    SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            AuthenticationEntryPoint entryPoint,
            AccessDeniedHandler accessDeniedHandler,
            UserRepository users,
            GoogleLoginService logins,
            AdminBootstrapProperties bootstrap,
            @Value("${server.servlet.session.cookie.name:LOFT_SESSION}") String sessionCookieName)
            throws Exception {
        CookieCsrfTokenRepository csrfTokens = CookieCsrfTokenRepository.withHttpOnlyFalse();
        csrfTokens.setCookieCustomizer(cookie -> cookie.sameSite("Lax"));
        CsrfTokenRequestAttributeHandler csrfHandler = new CsrfTokenRequestAttributeHandler();
        // null attribute name = load the (deferred) token on every request, which writes the cookie (R6).
        csrfHandler.setCsrfRequestAttributeName(null);

        http.authorizeHttpRequests(authorize -> authorize
                        .requestMatchers("/actuator/**", "/error")
                        .permitAll()
                        .requestMatchers("/oauth2/**", "/login/oauth2/**")
                        .permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/dev/login")
                        .permitAll()
                        .anyRequest()
                        .authenticated())
                .csrf(csrf -> csrf.csrfTokenRepository(csrfTokens).csrfTokenRequestHandler(csrfHandler))
                .requestCache(cache -> cache.requestCache(new NullRequestCache()))
                .exceptionHandling(exceptions ->
                        exceptions.authenticationEntryPoint(entryPoint).accessDeniedHandler(accessDeniedHandler))
                .oauth2Login(login -> login.loginPage("/login")
                        .userInfoEndpoint(userInfo -> userInfo.oidcUserService(
                                new LoftOidcUserService(new OidcUserService(), logins, bootstrap)))
                        .authorizedClientRepository(new DiscardingAuthorizedClientRepository())
                        .successHandler(new LoginSuccessHandler(users))
                        .failureHandler(new LoginFailureHandler()))
                .logout(logout -> logout.logoutUrl("/api/logout")
                        .logoutSuccessHandler(new HttpStatusReturningLogoutSuccessHandler(HttpStatus.NO_CONTENT))
                        .invalidateHttpSession(true)
                        .clearAuthentication(true)
                        .deleteCookies(sessionCookieName))
                .addFilterAfter(
                        new OnboardingGuardFilter(users, entryPoint, accessDeniedHandler), AuthorizationFilter.class);
        return http.build();
    }
}
