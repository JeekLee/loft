package com.jeeklee.loft.identity.api.security;

import com.jeeklee.loft.identity.api.config.AdminBootstrapProperties;
import com.jeeklee.loft.identity.api.session.SessionLogout;
import com.jeeklee.loft.identity.api.session.SessionLogoutListener;
import com.jeeklee.loft.identity.application.service.AccountPresentationService;
import com.jeeklee.loft.identity.application.service.GoogleLoginPresentationService;
import java.time.Duration;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserService;
import org.springframework.security.web.authentication.logout.LogoutHandler;
import org.springframework.security.web.csrf.CsrfTokenRepository;

@Configuration(proxyBeanMethods = false)
@org.springframework.context.annotation.Import({
    com.jeeklee.loft.shared.support.security.config.SecurityConfig.class,
    IdentityAuthorityVerifier.class,
    IdentityAccountSecurityPolicy.class
})
@EnableConfigurationProperties(AdminBootstrapProperties.class)
public class IdentityLoginConfig {
    @Bean
    com.jeeklee.loft.shared.support.security.spi.SecurityChainCustomizer identityLoginCustomizer(
            AccountPresentationService accountPresentationService,
            GoogleLoginPresentationService logins,
            AdminBootstrapProperties bootstrap,
            SessionLogout sessionLogout,
            @Value("${spring.session.timeout:30d}") Duration sessionTimeout) {
        return http -> http.oauth2Login(login -> login.loginPage("/login")
                        .authorizationEndpoint(endpoint ->
                                endpoint.authorizationRequestRepository(new ShortLivedAuthorizationRequestRepository()))
                        .userInfoEndpoint(userInfo -> userInfo.oidcUserService(
                                new LoftOidcUserService(new OidcUserService(), logins, bootstrap)))
                        .authorizedClientRepository(new DiscardingAuthorizedClientRepository())
                        .successHandler(new LoginSuccessHandler(accountPresentationService, sessionTimeout))
                        .failureHandler(new LoginFailureHandler()))
                .logout(logout -> logout.addLogoutHandler(sessionLogout));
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
