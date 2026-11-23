package com.jeeklee.loft.identity.api.security;

import com.jeeklee.loft.identity.application.repository.UserRepository;
import com.jeeklee.loft.identity.domain.model.user.Role;
import com.jeeklee.loft.identity.domain.model.user.UserId;
import java.util.function.Supplier;
import org.springframework.security.authentication.AuthenticationTrustResolver;
import org.springframework.security.authentication.AuthenticationTrustResolverImpl;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.authorization.AuthorizationManager;
import org.springframework.security.authorization.AuthorizationResult;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.access.intercept.RequestAuthorizationContext;

/**
 * Guards {@code /api/admin/**}: the session must carry {@code ROLE_ADMIN} <em>and</em> the stored account must still
 * be an admin. The session's authorities are a login-time snapshot (KI-005), so a demoted admin is refused at once;
 * a newly promoted user needs a new login. Anonymous callers are denied, which the chain answers with 401; logged-in
 * non-admins get 403 {@code COM-403}.
 */
final class CurrentAdminAuthorizationManager implements AuthorizationManager<RequestAuthorizationContext> {

    private static final String ROLE_ADMIN = "ROLE_ADMIN";

    private final UserRepository users;
    private final AuthenticationTrustResolver trustResolver = new AuthenticationTrustResolverImpl();

    CurrentAdminAuthorizationManager(UserRepository users) {
        this.users = users;
    }

    @Override
    public AuthorizationResult authorize(Supplier<Authentication> authentication, RequestAuthorizationContext context) {
        Authentication current = authentication.get();
        if (current == null || !current.isAuthenticated() || trustResolver.isAnonymous(current)) {
            return new AuthorizationDecision(false);
        }
        boolean sessionAdmin =
                current.getAuthorities().stream().anyMatch(authority -> ROLE_ADMIN.equals(authority.getAuthority()));
        return new AuthorizationDecision(sessionAdmin && storedAdmin(current.getName()));
    }

    /**
     * Still abstract in Spring Security 6 (deprecated in favour of {@link #authorize}); the filter calls
     * {@link #authorize}. Delete with the move to Spring Security 7.
     */
    @Deprecated
    @Override
    public AuthorizationDecision check(Supplier<Authentication> authentication, RequestAuthorizationContext context) {
        return (AuthorizationDecision) authorize(authentication, context);
    }

    private boolean storedAdmin(String principalName) {
        UserId id;
        try {
            id = new UserId(principalName);
        } catch (IllegalArgumentException e) {
            return false;
        }
        return users.findById(id).map(user -> user.role() == Role.ADMIN).orElse(false);
    }
}
