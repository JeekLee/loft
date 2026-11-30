package com.jeeklee.loft.api.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Dormant: NO bean or servlet/security registration. PR 4 must place before OAuth
 * entry points, using the original peer before ForwardedHeaderFilter wraps it.
 * The identity refresh boundary separately applies the VERIFIED family budget.
 */
public final class AuthAdmissionFilter extends OncePerRequestFilter {
    private final AuthAdmissionLimiter authAdmissionLimiter;

    public AuthAdmissionFilter(AuthAdmissionLimiter authAdmissionLimiter) {
        this.authAdmissionLimiter = authAdmissionLimiter;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        AuthAdmissionLimiter.Route route = route(
                request.getMethod(),
                new org.springframework.web.util.UrlPathHelper().getPathWithinApplication(request));
        if (route != null) {
            String forwarded = request.getHeader("X-Forwarded-For");
            int retry =
                    authAdmissionLimiter.acquireIp(route, request.getRemoteAddr(), forwarded == null ? "" : forwarded);
            if (retry > 0) {
                response.setStatus(429);
                response.setHeader("Retry-After", Integer.toString(retry));
                response.setHeader("Cache-Control", "no-store");
                response.setContentType("application/json");
                response.getWriter()
                        .write(
                                "{\"code\":\"COM-429\",\"message\":\"Too many requests, try again later\",\"timestamp\":\""
                                        + java.time.Instant.now() + "\"}");
                return;
            }
        }
        chain.doFilter(request, response);
    }

    private static AuthAdmissionLimiter.@org.jspecify.annotations.Nullable Route route(String method, String path) {
        if (method.equals("GET") && path.equals("/oauth2/authorization/google"))
            return AuthAdmissionLimiter.Route.GOOGLE_START;
        if (method.equals("GET") && path.equals("/login/oauth2/code/google"))
            return AuthAdmissionLimiter.Route.GOOGLE_CALLBACK;
        if (method.equals("POST") && path.equals("/api/auth/refresh")) return AuthAdmissionLimiter.Route.REFRESH;
        return null;
    }
}
