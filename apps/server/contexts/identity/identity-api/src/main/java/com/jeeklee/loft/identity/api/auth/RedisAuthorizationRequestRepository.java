package com.jeeklee.loft.identity.api.auth;

import com.jeeklee.loft.identity.application.dto.OAuthContext;
import com.jeeklee.loft.identity.application.port.OAuthContexts;
import com.jeeklee.loft.identity.application.service.TokenIssuance;
import com.jeeklee.loft.shared.support.security.utils.CookieUtil;
import jakarta.servlet.http.*;
import java.security.SecureRandom;
import java.time.Clock;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.web.AuthorizationRequestRepository;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest;

/** Browser-bound, single-consume context; reconstructs the raw nonce Spring hashes for ID token validation. */
@RequiredArgsConstructor
public final class RedisAuthorizationRequestRepository
        implements AuthorizationRequestRepository<OAuth2AuthorizationRequest> {
    private final OAuthContexts contexts;
    private final CookieUtil cookies;
    private final AuthCookieOutput output;
    private final ClientRegistrationRepository registrations;
    private final Clock clock;
    private final SecureRandom random = new SecureRandom();

    @Override
    public @Nullable OAuth2AuthorizationRequest loadAuthorizationRequest(HttpServletRequest request) {
        return null;
    }

    @Override
    public void saveAuthorizationRequest(
            @Nullable OAuth2AuthorizationRequest authorization,
            HttpServletRequest request,
            HttpServletResponse response) {
        if (authorization == null) return;
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String binding = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        String verifier = authorization.getAttribute("code_verifier");
        String nonce = authorization.getAttribute("nonce");
        if (verifier == null || nonce == null || authorization.getState() == null)
            throw new IllegalStateException("OAuth context missing");
        var now = clock.instant();
        try {
            contexts.create(new OAuthContext(
                    TokenIssuance.digest(authorization.getState()),
                    verifier,
                    nonce,
                    TokenIssuance.digest(binding),
                    authorization.getRedirectUri(),
                    now,
                    now.plusSeconds(600)));
        } catch (com.jeeklee.loft.shared.exception.AbstractException failure) {
            request.setAttribute("loft.oauthResult", "DEPENDENCY_ERROR");
            throw new org.springframework.security.oauth2.core.OAuth2AuthenticationException(
                    new org.springframework.security.oauth2.core.OAuth2Error("temporarily_unavailable"));
        }
        output.oauth(response, binding);
    }

    @Override
    public @Nullable OAuth2AuthorizationRequest removeAuthorizationRequest(
            HttpServletRequest request, HttpServletResponse response) {
        output.oauthFinished(response);
        request.setAttribute("loft.oauthResult", "MISSING");
        String state = request.getParameter("state");
        String binding;
        try {
            binding = cookies.read(request, "OAUTH");
        } catch (IllegalArgumentException ignored) {
            return null;
        }
        if (state == null || state.length() > 256) {
            request.setAttribute("loft.oauthResult", "STATE");
            return null;
        }
        if (binding == null || binding.length() > 128) {
            request.setAttribute("loft.oauthResult", "BINDING");
            return null;
        }
        final OAuthContext context;
        try {
            context = contexts.consumeObserved(
                            TokenIssuance.digest(state),
                            TokenIssuance.digest(binding),
                            result -> request.setAttribute("loft.oauthResult", result.name()))
                    .orElse(null);
        } catch (com.jeeklee.loft.shared.exception.AbstractException failure) {
            request.setAttribute("loft.oauthResult", "DEPENDENCY_ERROR");
            throw new org.springframework.security.oauth2.core.OAuth2AuthenticationException(
                    new org.springframework.security.oauth2.core.OAuth2Error("temporarily_unavailable"));
        }
        if (context == null) return null;
        if (!clock.instant().isBefore(context.expiresAt())) {
            request.setAttribute("loft.oauthResult", "EXPIRED");
            return null;
        }
        request.setAttribute("loft.oauthResult", "OK");
        var google = registrations.findByRegistrationId("google");
        String nonceHash = Base64.getUrlEncoder()
                .withoutPadding()
                .encodeToString(HexFormat.of().parseHex(TokenIssuance.digest(context.nonce())));
        return OAuth2AuthorizationRequest.authorizationCode()
                .authorizationUri(google.getProviderDetails().getAuthorizationUri())
                .clientId(google.getClientId())
                .redirectUri(context.redirectUri())
                .scopes(google.getScopes())
                .state(state)
                .attributes(Map.of(
                        "registration_id", "google", "nonce", context.nonce(), "code_verifier", context.verifier()))
                .additionalParameters(Map.of(
                        "nonce", nonceHash, "code_challenge", context.challenge(), "code_challenge_method", "S256"))
                .build();
    }
}
