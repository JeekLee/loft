package com.jeeklee.loft.identity.api.security;

import com.jeeklee.loft.identity.api.config.AdminBootstrapProperties;
import com.jeeklee.loft.identity.application.service.GoogleLoginService;
import com.jeeklee.loft.identity.domain.model.user.GoogleAccount;
import com.jeeklee.loft.identity.domain.model.user.User;
import com.jeeklee.loft.shared.exception.AbstractException;
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserRequest;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserService;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2ErrorCodes;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;

/**
 * Google OIDC login → Loft account: signs up or updates the user through {@link GoogleLoginService} (which
 * applies the admin bootstrap rule) and returns a {@link LoftOidcUser} whose name is the {@link
 * com.jeeklee.loft.identity.domain.model.user.UserId}. A missing email ({@code missing_email}) or a use-case error
 * such as a COM-409 save conflict ({@code server_error}) fails the login: {@code /login?error=<code>}.
 */
public class LoftOidcUserService implements OAuth2UserService<OidcUserRequest, OidcUser> {

    static final String MISSING_EMAIL = "missing_email";

    private final OAuth2UserService<OidcUserRequest, OidcUser> delegate;
    private final GoogleLoginService logins;
    private final AdminBootstrapProperties bootstrap;

    public LoftOidcUserService(
            OAuth2UserService<OidcUserRequest, OidcUser> delegate,
            GoogleLoginService logins,
            AdminBootstrapProperties bootstrap) {
        this.delegate = delegate;
        this.logins = logins;
        this.bootstrap = bootstrap;
    }

    @Override
    public OidcUser loadUser(OidcUserRequest userRequest) {
        OidcUser google = delegate.loadUser(userRequest);
        String email = google.getEmail();
        if (email == null || email.isBlank()) {
            throw new OAuth2AuthenticationException(new OAuth2Error(MISSING_EMAIL));
        }
        GoogleAccount account =
                new GoogleAccount(google.getSubject(), email, Boolean.TRUE.equals(google.getEmailVerified()));
        User user;
        try {
            user = logins.login(account, bootstrap.email());
        } catch (AbstractException e) {
            // e.g. COM-409 when a concurrent login/rename of the same user wins the optimistic lock. Only an
            // AuthenticationException reaches the failure handler; anything else would be a 500 on the callback.
            throw new OAuth2AuthenticationException(
                    new OAuth2Error(OAuth2ErrorCodes.SERVER_ERROR),
                    e.errorCode().getCode(),
                    e);
        }
        return LoftOidcUser.of(user, google.getIdToken(), google.getUserInfo());
    }
}
