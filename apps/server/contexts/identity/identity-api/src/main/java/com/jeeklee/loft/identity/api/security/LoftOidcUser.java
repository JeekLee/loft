package com.jeeklee.loft.identity.api.security;

import com.jeeklee.loft.identity.domain.model.user.Role;
import com.jeeklee.loft.identity.domain.model.user.User;
import com.jeeklee.loft.identity.domain.model.user.UserId;
import java.io.Serial;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.core.oidc.IdTokenClaimNames;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.OidcUserInfo;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;

/**
 * The logged-in Loft user, stored in the session's security context. {@link #getName()} is the {@link UserId}
 * value (not the Google subject), so {@code Principal#getName()} and Spring Session's principal-name index
 * identify the Loft account (R4).
 *
 * <p>Authorities ({@code ROLE_USER}, plus {@code ROLE_ADMIN}) are a snapshot from login time. Onboarding and
 * existence are not cached here; {@link OnboardingGuardFilter} reads them per request (R5).
 */
public final class LoftOidcUser extends DefaultOidcUser
        implements com.jeeklee.loft.shared.support.security.dto.UserPrincipal {

    @Serial
    private static final long serialVersionUID = 1L;

    private final String userId;

    private LoftOidcUser(UserId userId, Role role, OidcIdToken idToken, @Nullable OidcUserInfo userInfo) {
        super(authoritiesFor(role), idToken, userInfo, IdTokenClaimNames.SUB);
        this.userId = userId.value();
    }

    public static LoftOidcUser of(User user, OidcIdToken idToken, @Nullable OidcUserInfo userInfo) {
        return new LoftOidcUser(user.id(), user.role(), idToken, userInfo);
    }

    @Override
    public String getUserId() {
        return userId;
    }

    public UserId userId() {
        return new UserId(userId);
    }

    @Override
    public String getName() {
        return userId;
    }

    private static List<GrantedAuthority> authoritiesFor(Role role) {
        return role == Role.ADMIN
                ? List.of(new SimpleGrantedAuthority("ROLE_USER"), new SimpleGrantedAuthority("ROLE_ADMIN"))
                : List.of(new SimpleGrantedAuthority("ROLE_USER"));
    }
}
