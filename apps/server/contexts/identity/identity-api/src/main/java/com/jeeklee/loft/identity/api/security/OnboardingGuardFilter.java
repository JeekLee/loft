package com.jeeklee.loft.identity.api.security;

import com.jeeklee.loft.identity.application.repository.UserRepository;
import com.jeeklee.loft.identity.domain.exception.IdentityErrorCode;
import com.jeeklee.loft.identity.domain.model.user.User;
import com.jeeklee.loft.identity.domain.model.user.UserId;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import java.util.Optional;
import java.util.Set;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AuthenticationTrustResolver;
import org.springframework.security.authentication.AuthenticationTrustResolverImpl;
import org.springframework.security.authentication.InsufficientAuthenticationException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Runs after authorization for logged-in callers of {@code /api/**} and {@code /ws}. Reads the account from
 * {@link UserRepository} on every such request (one primary-key lookup; R5), so a nickname or avatar set in this
 * session counts at once and a deleted account cannot keep using its session:
 *
 * <ul>
 *   <li>account gone (deleted, or the principal is not a Loft user id) → session invalidated, {@code 401
 *       COM-401};
 *   <li>not onboarded yet (no nickname or no avatar, {@code User.onboarded()}; M2 W4) → {@code 403 IDN-004},
 *       except for the onboarding allow-list ({@code GET /api/me}, {@code PUT /api/me/nickname}, {@code PUT
 *       /api/me/avatar}, {@code DELETE /api/me}, {@code POST /api/logout}).
 * </ul>
 *
 * {@code POST /api/dev/login} (dev/e2e only) is not guarded, so a test can switch accounts from any session.
 * Errors are written by the chain's own entry point and access-denied handler; the IDN-004 code travels as the
 * {@link AccessDeniedException}'s cause. Not a bean: {@link SecurityConfig} adds it to the security chain only
 * (a bean would also be registered as a plain servlet filter).
 */
public class OnboardingGuardFilter extends OncePerRequestFilter {

    private static final Set<String> ALLOWED_BEFORE_ONBOARDING =
            Set.of("GET /api/me", "PUT /api/me/nickname", "PUT /api/me/avatar", "DELETE /api/me", "POST /api/logout");

    private static final String DEV_LOGIN = "POST /api/dev/login";

    private final com.jeeklee.loft.shared.support.security.handler.AuthorityChecks authorityChecks;
    private final UserRepository users;
    private final AuthenticationEntryPoint entryPoint;
    private final AccessDeniedHandler accessDeniedHandler;
    private final AuthenticationTrustResolver trustResolver = new AuthenticationTrustResolverImpl();

    public OnboardingGuardFilter(
            UserRepository users,
            AuthenticationEntryPoint entryPoint,
            AccessDeniedHandler accessDeniedHandler,
            com.jeeklee.loft.shared.support.security.handler.AuthorityChecks authorityChecks) {
        this.authorityChecks = authorityChecks;
        this.users = users;
        this.entryPoint = entryPoint;
        this.accessDeniedHandler = accessDeniedHandler;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String path = pathWithinApplication(request);
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !isGuarded(request.getMethod(), path) || !isLoggedIn(authentication)) {
            chain.doFilter(request, response);
            return;
        }
        // Preserve the old authorization-before-onboarding error precedence on admin paths.
        // Controller annotations remain mandatory and independently enforce the same support policy.
        if (path.equals("/api/admin") || path.startsWith("/api/admin/")) {
            try {
                new com.jeeklee.loft.shared.support.security.handler.AuthorityChecks(
                                new IdentityAuthorityVerifier(users))
                        .require(authentication, com.jeeklee.loft.shared.support.security.enums.Authority.ADMIN);
            } catch (AccessDeniedException denied) {
                accessDeniedHandler.handle(request, response, denied);
                return;
            }
        }
        Optional<User> user = findUser(authentication.getName());
        if (user.isEmpty()) {
            HttpSession session = request.getSession(false);
            if (session != null) {
                session.invalidate();
            }
            SecurityContextHolder.clearContext();
            entryPoint.commence(request, response, new InsufficientAuthenticationException("Account no longer exists"));
            return;
        }
        if (!user.get().onboarded() && !ALLOWED_BEFORE_ONBOARDING.contains(request.getMethod() + " " + path)) {
            accessDeniedHandler.handle(
                    request,
                    response,
                    new AccessDeniedException(
                            "Onboarding required", ExceptionCreator.create(IdentityErrorCode.ONBOARDING_REQUIRED)));
            return;
        }
        chain.doFilter(request, response);
    }

    private Optional<User> findUser(String principalName) {
        UserId id;
        try {
            id = new UserId(principalName);
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
        return users.findById(id);
    }

    private boolean isLoggedIn(Authentication authentication) {
        return authentication.isAuthenticated() && !trustResolver.isAnonymous(authentication);
    }

    private static boolean isGuarded(String method, String path) {
        if (DEV_LOGIN.equals(method + " " + path)) {
            // Switching dev accounts (e2e) must work from any session; the endpoint exists only in dev/e2e.
            return false;
        }
        return path.startsWith("/api/") || path.equals("/ws");
    }

    private static String pathWithinApplication(HttpServletRequest request) {
        return request.getRequestURI().substring(request.getContextPath().length());
    }
}
