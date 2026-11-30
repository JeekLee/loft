package com.jeeklee.loft.shared.support.realtime;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.HashMap;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.ServletServerHttpRequest;
import org.springframework.http.server.ServletServerHttpResponse;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.server.support.OriginHandshakeInterceptor;

/**
 * The {@code /ws} origin check in front of the security filter chain (final review Minor 5): a handshake from an
 * origin that is neither the same origin nor in {@code loft.realtime.allowed-origins} gets 403 before any session or
 * account is looked at. It runs the same {@link OriginHandshakeInterceptor} as the handshake itself (which keeps its
 * own copy, defence in depth), after the forwarded-header filter, so "same origin" means the public origin behind
 * nginx. Without it a foreign origin without a session got the login's 401, and the deployed origin list could not be
 * checked without logging in.
 */
final class RealtimeOriginFilter extends OncePerRequestFilter {

    private final OriginHandshakeInterceptor origins;
    private final WebSocketHandler handler;
    private final RealtimeConnections connections;

    RealtimeOriginFilter(
            OriginHandshakeInterceptor origins, WebSocketHandler handler, RealtimeConnections connections) {
        this.origins = origins;
        this.handler = handler;
        this.connections = connections;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        boolean allowed;
        try {
            allowed = origins.beforeHandshake(
                    new ServletServerHttpRequest(request),
                    new ServletServerHttpResponse(response),
                    handler,
                    new HashMap<>());
        } catch (Exception e) {
            throw new ServletException(e);
        }
        if (!allowed) {
            response.setStatus(HttpStatus.FORBIDDEN.value());
            return;
        }
        AuthRegistrationFence.Ticket ticket;
        try {
            ticket = connections.beginHandshake();
        } catch (IllegalStateException full) {
            response.setStatus(503);
            return;
        }
        request.setAttribute(RealtimeConnections.AUTH_TICKET, ticket);
        try {
            chain.doFilter(request, response);
        } finally {
            if (!Boolean.TRUE.equals(request.getAttribute("loft.authTransferred")) || response.getStatus() != 101)
                connections.releaseHandshake(ticket);
        }
    }
}
