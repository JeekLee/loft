package com.jeeklee.loft.shared.support.security.filter;

import com.jeeklee.loft.shared.support.security.spi.AccountSecurityPolicy;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.AuthenticationTrustResolver;
import org.springframework.security.authentication.AuthenticationTrustResolverImpl;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/** Runs after authorization. The BC answers account existence and per-request access decisions. */
@RequiredArgsConstructor
public class AccountStateFilter extends OncePerRequestFilter {
    private final AccountSecurityPolicy accountSecurityPolicy;
    private final AuthenticationTrustResolver trustResolver = new AuthenticationTrustResolverImpl();

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String path = request.getRequestURI().substring(request.getContextPath().length());
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null
                && authentication.isAuthenticated()
                && !trustResolver.isAnonymous(authentication)
                && (path.startsWith("/api/") || path.equals("/ws"))) {
            accountSecurityPolicy.checkRequest(authentication.getName(), request);
        }
        chain.doFilter(request, response);
    }
}
