package com.jeeklee.loft.identity.api.security;

import com.jeeklee.loft.identity.application.dto.UserData;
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
 * The logged-in Loft user, stored in the session's security context. {@link #getName()} is the {@code user id}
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

    private LoftOidcUser(String userId, String role, OidcIdToken idToken, @Nullable OidcUserInfo userInfo) {
        super(authoritiesFor(role), idToken, userInfo, IdTokenClaimNames.SUB);
        this.userId = userId;
    }

    public static LoftOidcUser of(UserData user, OidcIdToken idToken, @Nullable OidcUserInfo userInfo) {
        return new LoftOidcUser(user.id(), user.role(), idToken, userInfo);
    }

    @Override
    public String getUserId() {
        return userId;
    }

    public String userId() {
        return userId;
    }

    @Override
    public String getName() {
        return userId;
    }

    private static List<GrantedAuthority> authoritiesFor(String role) {
        return "ADMIN".equals(role)
                ? List.of(new SimpleGrantedAuthority("ROLE_USER"), new SimpleGrantedAuthority("ROLE_ADMIN"))
                : List.of(new SimpleGrantedAuthority("ROLE_USER"));
    }
}
