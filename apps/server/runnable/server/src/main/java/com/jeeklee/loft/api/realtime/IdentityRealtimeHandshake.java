package com.jeeklee.loft.api.realtime;

import com.jeeklee.loft.identity.application.repository.UserRepository;
import com.jeeklee.loft.identity.domain.exception.IdentityErrorCode;
import com.jeeklee.loft.identity.domain.model.user.User;
import com.jeeklee.loft.identity.domain.model.user.UserId;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import com.jeeklee.loft.shared.support.realtime.RealtimeHandshakePolicy;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.security.Principal;
import java.util.Map;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.http.server.ServletServerHttpRequest;
import org.springframework.http.server.ServletServerHttpResponse;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AuthenticationTrustResolver;
import org.springframework.security.authentication.AuthenticationTrustResolverImpl;
import org.springframework.security.authentication.InsufficientAuthenticationException;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.WebSocketHandler;

/**
 * Admits a {@code /ws} handshake only for a logged-in, onboarded account and binds it to the socket session
 * ({@link RealtimeSessionAttributes}). Failures are HTTP errors before the upgrade, written by the same entry point
 * and access-denied handler as the security chain: {@code 401 COM-401} (no login, or the account is gone) and
 * {@code 403 IDN-004} (not onboarded yet: no nickname or no avatar).
 *
 * <p>Defense in depth: the security chain ({@code SecurityConfig} + {@code OnboardingGuardFilter}) already answers
 * these cases for {@code /ws} before the request reaches the handshake handler, with the same rule (account read by
 * principal name on every request). This interceptor re-checks so the socket is never opened without a bound,
 * onboarded {@link UserId}, and it is the only place that writes the session attributes.
 */
@Component
@RequiredArgsConstructor
public class IdentityRealtimeHandshake implements RealtimeHandshakePolicy {

    private final UserRepository userRepository;
    private final AuthenticationEntryPoint authenticationEntryPoint;
    private final AccessDeniedHandler accessDeniedHandler;
    private final AuthenticationTrustResolver trustResolver = new AuthenticationTrustResolverImpl();

    @Override
    public boolean beforeHandshake(
            ServerHttpRequest request,
            ServerHttpResponse response,
            WebSocketHandler wsHandler,
            Map<String, Object> attributes)
            throws Exception {
        if (!(request instanceof ServletServerHttpRequest servletRequest)
                || !(response instanceof ServletServerHttpResponse servletResponse)) {
            throw new IllegalStateException("Realtime handshake outside a servlet container");
        }
        HttpServletRequest httpRequest = servletRequest.getServletRequest();
        HttpServletResponse httpResponse = servletResponse.getServletResponse();

        Optional<User> user = findUser(request.getPrincipal());
        if (user.isEmpty()) {
            authenticationEntryPoint.commence(
                    httpRequest, httpResponse, new InsufficientAuthenticationException("Realtime needs a login"));
            return false;
        }
        if (!user.get().onboarded()) {
            accessDeniedHandler.handle(
                    httpRequest,
                    httpResponse,
                    new AccessDeniedException(
                            "Onboarding required", ExceptionCreator.create(IdentityErrorCode.ONBOARDING_REQUIRED)));
            return false;
        }
        attributes.put(RealtimeSessionAttributes.USER_ID, user.get().id().value());
        HttpSession session = httpRequest.getSession(false);
        if (session != null) {
            attributes.put(RealtimeSessionAttributes.HTTP_SESSION_ID, session.getId());
        }
        return true;
    }

    @Override
    public void afterHandshake(
            ServerHttpRequest request,
            ServerHttpResponse response,
            WebSocketHandler wsHandler,
            @Nullable Exception exception) {}

    private Optional<User> findUser(@Nullable Principal principal) {
        if (!(principal instanceof Authentication authentication)
                || !authentication.isAuthenticated()
                || trustResolver.isAnonymous(authentication)) {
            return Optional.empty();
        }
        UserId id;
        try {
            id = new UserId(
                    authentication.getPrincipal()
                                    instanceof com.jeeklee.loft.shared.support.security.dto.UserPrincipal caller
                            ? caller.getUserId()
                            : authentication.getName());
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
        return userRepository.findById(id);
    }
}
