package com.jeeklee.loft.shared.support.security.config;

import com.jeeklee.loft.shared.support.security.filter.AccountStateFilter;
import com.jeeklee.loft.shared.support.security.filter.SecurityExceptionHandlerFilter;
import com.jeeklee.loft.shared.support.security.spi.*;
import java.util.List;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import org.springframework.security.web.authentication.logout.HttpStatusReturningLogoutSuccessHandler;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;
import org.springframework.security.web.savedrequest.NullRequestCache;

/** Shared HTTP security mechanism. BCs contribute decisions and login providers through SPIs. */
@Configuration(proxyBeanMethods = false)
@org.springframework.context.annotation.Import(SecuritySupportConfig.class)
public class SecurityConfig {
    @Bean
    SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            AuthenticationEntryPoint entryPoint,
            AccessDeniedHandler accessDeniedHandler,
            AccountSecurityPolicy accountSecurityPolicy,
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
                    // All admin routes require login through the general rule; authority belongs to the aspect.
                    authorize.anyRequest().authenticated();
                })
                .csrf(csrf -> csrf.csrfTokenRepository(csrfTokens).csrfTokenRequestHandler(csrfHandler))
                .requestCache(cache -> cache.requestCache(new NullRequestCache()))
                .exceptionHandling(exceptions ->
                        exceptions.authenticationEntryPoint(entryPoint).accessDeniedHandler(accessDeniedHandler))
                .logout(logout -> logout.logoutUrl("/api/logout")
                        .logoutSuccessHandler(new HttpStatusReturningLogoutSuccessHandler(HttpStatus.NO_CONTENT))
                        .invalidateHttpSession(true)
                        .clearAuthentication(true))
                .addFilterAfter(new AccountStateFilter(accountSecurityPolicy), AuthorizationFilter.class)
                .addFilterBefore(
                        new SecurityExceptionHandlerFilter(securityErrorWriter, securityExceptionObservers),
                        org.springframework.security.web.context.SecurityContextHolderFilter.class);
        for (SecurityChainCustomizer customizer : securityChainCustomizers) customizer.customize(http);
        return http.build();
    }
}
