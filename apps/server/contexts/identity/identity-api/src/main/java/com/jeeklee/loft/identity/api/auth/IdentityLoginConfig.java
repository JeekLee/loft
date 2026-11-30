package com.jeeklee.loft.identity.api.auth;

import com.jeeklee.loft.identity.api.config.AdminBootstrapProperties;
import com.jeeklee.loft.identity.application.port.OAuthContexts;
import com.jeeklee.loft.identity.application.service.*;
import com.jeeklee.loft.shared.support.security.utils.CookieUtil;
import java.time.Clock;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserService;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.web.DefaultOAuth2AuthorizationRequestResolver;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizationRequestCustomizers;
import org.springframework.security.web.csrf.CsrfTokenRepository;

@Configuration(proxyBeanMethods = false)
@org.springframework.context.annotation.Import(com.jeeklee.loft.shared.support.security.config.SecurityConfig.class)
@EnableConfigurationProperties(AdminBootstrapProperties.class)
public class IdentityLoginConfig {
    @Bean
    com.jeeklee.loft.shared.support.security.spi.SecurityChainCustomizer identityLoginCustomizer(
            GoogleLoginPresentationService logins,
            AdminBootstrapProperties bootstrap,
            AccountPresentationService accounts,
            TokenIssuance issuance,
            AuthCookieOutput output,
            CookieUtil cookies,
            OAuthContexts contexts,
            Clock clock,
            CsrfTokenRepository csrf,
            ClientRegistrationRepository registrations) {
        var resolver = new DefaultOAuth2AuthorizationRequestResolver(registrations, "/oauth2/authorization");
        resolver.setAuthorizationRequestCustomizer(OAuth2AuthorizationRequestCustomizers.withPkce());
        return http -> http.oauth2Login(login -> {
            login.addObjectPostProcessor(
                    new org.springframework.security.config.ObjectPostProcessor<
                            org.springframework.security.oauth2.client.web.OAuth2AuthorizationRequestRedirectFilter>() {
                        @Override
                        public <
                                        O extends
                                                org.springframework.security.oauth2.client.web
                                                                .OAuth2AuthorizationRequestRedirectFilter>
                                O postProcess(O filter) {
                            filter.setRequestCache(
                                    new org.springframework.security.web.savedrequest.NullRequestCache());
                            filter.setAuthenticationFailureHandler((request, response, exception) -> {
                                output.oauthFinished(response);
                                new LoginFailureHandler().onAuthenticationFailure(request, response, exception);
                            });
                            return filter;
                        }
                    });
            login.loginPage("/login")
                    .authorizationEndpoint(endpoint -> endpoint.authorizationRequestResolver(resolver)
                            .authorizationRequestRepository(new RedisAuthorizationRequestRepository(
                                    contexts, cookies, output, registrations, clock)))
                    .userInfoEndpoint(info ->
                            info.oidcUserService(new LoftOidcUserService(new OidcUserService(), logins, bootstrap)))
                    .authorizedClientRepository(new DiscardingAuthorizedClientRepository())
                    .securityContextRepository(
                            new org.springframework.security.web.context.NullSecurityContextRepository())
                    .successHandler(new LoginSuccessHandler(accounts, issuance, output, csrf))
                    .failureHandler((request, response, exception) -> {
                        output.oauthFinished(response);
                        new LoginFailureHandler().onAuthenticationFailure(request, response, exception);
                    });
        });
    }
}
