package com.jeeklee.loft.shared.support.security.realtime;

import com.jeeklee.loft.shared.exception.AbstractException;
import com.jeeklee.loft.shared.exception.CommonErrorCode;
import com.jeeklee.loft.shared.exception.UnauthorizedException;
import com.jeeklee.loft.shared.support.realtime.RealtimeHandshakePolicy;
import com.jeeklee.loft.shared.support.realtime.RealtimeSessionAttributes;
import com.jeeklee.loft.shared.support.security.filter.SecurityExceptionHandlerFilter;
import com.jeeklee.loft.shared.support.security.jwt.*;
import com.jeeklee.loft.shared.support.security.spi.SecurityErrorWriter;
import com.jeeklee.loft.shared.support.security.spi.SecurityExceptionObserver;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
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

        JwtPrincipal caller;
        try {
            Principal principal = request.getPrincipal();
            if (!(principal instanceof Authentication authentication)
                    || !authentication.isAuthenticated()
                    || trustResolver.isAnonymous(authentication)) {
                throw new UnauthorizedException(CommonErrorCode.UNAUTHENTICATED);
            }
            if (!(authentication.getPrincipal() instanceof JwtPrincipal jwt)
                    || jwt.kind() != TokenKind.ACCESS
                    || jwt.getAuthorities().stream()
                            .noneMatch(role -> role.getAuthority().equals("ROLE_USER")))
                throw com.jeeklee.loft.shared.exception.ExceptionCreator.create(
                        com.jeeklee.loft.shared.support.security.exception.SecurityErrorCode.PERMISSION_REQUIRED);
            caller = jwt;
        } catch (AbstractException exception) {
            new SecurityExceptionHandlerFilter(securityErrorWriter, securityExceptionObservers)
                    .handle(httpRequest, httpResponse, exception);
            return false;
        }
        attributes.put(RealtimeSessionAttributes.USER_ID, caller.userId());
        attributes.put(RealtimeSessionAttributes.FAMILY_ID, caller.familyId());
        attributes.put(RealtimeSessionAttributes.AUTH_VERSION, caller.authVersion());
        attributes.put(RealtimeSessionAttributes.EXPIRES_AT, caller.expiresAt());
        attributes.put(
                com.jeeklee.loft.shared.support.realtime.RealtimeConnections.AUTH_TICKET,
                httpRequest.getAttribute(com.jeeklee.loft.shared.support.realtime.RealtimeConnections.AUTH_TICKET));
        httpRequest.setAttribute("loft.authTransferred", true);
        return true;
    }

    @Override
    public void afterHandshake(
            ServerHttpRequest request,
            ServerHttpResponse response,
            WebSocketHandler wsHandler,
            @Nullable Exception exception) {}
}
