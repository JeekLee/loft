package com.jeeklee.loft.identity.api.auth;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.jeeklee.loft.identity.application.dto.OAuthContext;
import com.jeeklee.loft.identity.application.port.OAuthContexts;
import com.jeeklee.loft.identity.application.service.TokenIssuance;
import com.jeeklee.loft.shared.support.security.utils.CookieUtil;
import jakarta.servlet.http.Cookie;
import java.time.Clock;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.*;
import org.springframework.security.oauth2.client.registration.*;
import org.springframework.security.oauth2.client.web.*;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest;

class RedisAuthorizationRequestRepositoryTest {
    @Test
    void reconstructsTheActualSpringPkceAndHashedNonceRequestWithoutASession() {
        var registration = ClientRegistration.withRegistrationId("google")
                .clientId("test-client")
                .clientSecret("test-secret")
                .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
                .redirectUri("{baseUrl}/login/oauth2/code/{registrationId}")
                .scope("openid", "email", "profile")
                .authorizationUri("https://accounts.example/authorize")
                .tokenUri("https://accounts.example/token")
                .jwkSetUri("https://accounts.example/keys")
                .userNameAttributeName("sub")
                .build();
        var registrations = new InMemoryClientRegistrationRepository(registration);
        var resolver = new DefaultOAuth2AuthorizationRequestResolver(registrations, "/oauth2/authorization");
        resolver.setAuthorizationRequestCustomizer(OAuth2AuthorizationRequestCustomizers.withPkce());
        var contexts = mock(OAuthContexts.class);
        when(contexts.consumeObserved(anyString(), anyString(), any())).thenCallRealMethod();
        var clock = Clock.systemUTC();
        var repository = new RedisAuthorizationRequestRepository(
                contexts,
                new CookieUtil(false),
                new AuthCookieOutput(new CookieUtil(false), clock),
                registrations,
                clock);
        var start = new MockHttpServletRequest("GET", "/oauth2/authorization/google");
        start.setServletPath("/oauth2/authorization/google");
        OAuth2AuthorizationRequest original = resolver.resolve(start);
        assertThat(original).isNotNull();
        var response = new MockHttpServletResponse();
        repository.saveAuthorizationRequest(original, start, response);
        var captured = ArgumentCaptor.forClass(OAuthContext.class);
        verify(contexts).create(captured.capture());
        OAuthContext stored = captured.getValue();
        assertThat(stored.nonce()).isEqualTo(original.getAttribute("nonce"));
        assertThat(stored.verifier()).isEqualTo(original.getAttribute("code_verifier"));
        assertThat(stored.stateDigest()).isEqualTo(TokenIssuance.digest(original.getState()));
        assertThat(start.getSession(false)).isNull();
        var callback = new MockHttpServletRequest("GET", "/login/oauth2/code/google");
        callback.setParameter("state", original.getState());
        callback.setCookies(
                new Cookie("LOFT_OAUTH", response.getCookie("LOFT_OAUTH").getValue()));
        when(contexts.consume(stored.stateDigest(), stored.bindingDigest()))
                .thenReturn(Optional.of(stored), Optional.empty());
        var reconstructed = repository.removeAuthorizationRequest(callback, new MockHttpServletResponse());
        assertThat(reconstructed).isNotNull();
        assertThat(reconstructed.getAttributes()).isEqualTo(original.getAttributes());
        assertThat(reconstructed.getAdditionalParameters()).isEqualTo(original.getAdditionalParameters());
        assertThat(reconstructed.getRedirectUri()).isEqualTo(original.getRedirectUri());
        assertThat(reconstructed.getAuthorizationUri()).isEqualTo(original.getAuthorizationUri());
        assertThat(reconstructed.getScopes()).isEqualTo(original.getScopes());
        assertThat(reconstructed.getClientId()).isEqualTo(original.getClientId());
        assertThat(repository.removeAuthorizationRequest(callback, new MockHttpServletResponse()))
                .isNull();
        assertThat(callback.getSession(false)).isNull();
    }
}
