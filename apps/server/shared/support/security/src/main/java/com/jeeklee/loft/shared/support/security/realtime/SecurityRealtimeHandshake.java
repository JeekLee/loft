package com.jeeklee.loft.shared.support.security.realtime;

import com.jeeklee.loft.shared.exception.AbstractException;
import com.jeeklee.loft.shared.exception.CommonErrorCode;
import com.jeeklee.loft.shared.exception.UnauthorizedException;
import com.jeeklee.loft.shared.support.realtime.RealtimeHandshakePolicy;
import com.jeeklee.loft.shared.support.realtime.RealtimeSessionAttributes;
import com.jeeklee.loft.shared.support.security.filter.SecurityExceptionHandlerFilter;
import com.jeeklee.loft.shared.support.security.spi.AccountSecurityPolicy;
import com.jeeklee.loft.shared.support.security.spi.SecurityErrorWriter;
import com.jeeklee.loft.shared.support.security.spi.SecurityExceptionObserver;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.security.Principal;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.http.server.ServletServerHttpRequest;
import org.springframework.http.server.ServletServerHttpResponse;
import org.springframework.security.authentication.AuthenticationTrustResolver;
import org.springframework.security.authentication.AuthenticationTrustResolverImpl;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.WebSocketHandler;

/** Admits and binds sockets using current BC account decisions, independently of HTTP routing. */
@Component
@RequiredArgsConstructor
public class SecurityRealtimeHandshake implements RealtimeHandshakePolicy {

    private final AccountSecurityPolicy accountSecurityPolicy;
    private final SecurityErrorWriter securityErrorWriter;
    private final List<SecurityExceptionObserver> securityExceptionObservers;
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

        String userId;
        try {
            Principal principal = request.getPrincipal();
            if (!(principal instanceof Authentication authentication)
                    || !authentication.isAuthenticated()
                    || trustResolver.isAnonymous(authentication)) {
                throw new UnauthorizedException(CommonErrorCode.UNAUTHENTICATED);
            }
            String id = authentication.getPrincipal()
                            instanceof com.jeeklee.loft.shared.support.security.dto.UserPrincipal caller
                    ? caller.getUserId()
                    : authentication.getName();
            userId = accountSecurityPolicy.requireRealtimeAccount(id);
        } catch (AbstractException exception) {
            new SecurityExceptionHandlerFilter(securityErrorWriter, securityExceptionObservers)
                    .handle(httpRequest, httpResponse, exception);
            return false;
        }
        attributes.put(RealtimeSessionAttributes.USER_ID, userId);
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
}
