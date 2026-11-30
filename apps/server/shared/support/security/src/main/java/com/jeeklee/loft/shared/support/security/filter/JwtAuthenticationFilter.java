package com.jeeklee.loft.shared.support.security.filter;

import com.jeeklee.loft.shared.exception.ExceptionCreator;
import com.jeeklee.loft.shared.support.security.exception.SecurityErrorCode;
import com.jeeklee.loft.shared.support.security.jwt.*;
import com.jeeklee.loft.shared.support.security.utils.CookieUtil;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.IOException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.web.filter.OncePerRequestFilter;

/** Dormant primitive: neither a bean nor registered in the session chain. J2 supplies bypass matchers. */
public final class JwtAuthenticationFilter extends OncePerRequestFilter {
    private final JwtResolver resolver;
    private final CookieUtil cookies;
    private final RequestMatcher bypass;

    public JwtAuthenticationFilter(JwtResolver resolver, CookieUtil cookies, RequestMatcher bypass) {
        this.resolver = resolver;
        this.cookies = cookies;
        this.bypass = bypass;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return bypass.matches(request);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        request.setAttribute("loft.jwtVerifyStarted", System.nanoTime());
        String access, temp;
        try {
            access = cookies.read(request, "ACCESS");
        } catch (IllegalArgumentException e) {
            throw ExceptionCreator.create(SecurityErrorCode.ACCESS_TOKEN_INVALID);
        }
        try {
            temp = cookies.read(request, "TEMP");
        } catch (IllegalArgumentException e) {
            throw ExceptionCreator.create(SecurityErrorCode.TEMP_TOKEN_INVALID);
        }
        if (access == null && temp == null) {
            if (request.getCookies() != null
                    && java.util.Arrays.stream(request.getCookies())
                            .anyMatch(cookie -> cookie.getName().equals(cookies.name("REFRESH")))) {
                response.setHeader("X-Loft-Auth-Failure", "pre-controller");
                throw ExceptionCreator.create(SecurityErrorCode.ACCESS_TOKEN_NOT_FOUND);
            }
            chain.doFilter(request, response);
            return;
        }
        JwtPrincipal principal;
        try {
            principal = resolver.resolve(
                    access != null ? access : temp, access != null ? TokenKind.ACCESS : TokenKind.TEMP);
        } catch (com.jeeklee.loft.shared.exception.AbstractException exception) {
            if (exception.errorCode() == SecurityErrorCode.ACCESS_TOKEN_EXPIRED)
                response.setHeader("X-Loft-Auth-Failure", "pre-controller");
            throw exception;
        }
        var previous = SecurityContextHolder.getContext();
        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(principal, null, principal.getAuthorities()));
        SecurityContextHolder.setContext(context);
        try {
            chain.doFilter(request, response);
        } finally {
            SecurityContextHolder.setContext(previous);
        }
    }
}
