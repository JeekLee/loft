package com.jeeklee.loft.identity.api.dev;

import com.jeeklee.loft.identity.api.security.AdminBootstrapProperties;
import com.jeeklee.loft.identity.api.security.LoftOidcUser;
import com.jeeklee.loft.identity.application.service.AvatarService;
import com.jeeklee.loft.identity.application.service.GoogleLoginService;
import com.jeeklee.loft.identity.application.service.NicknameService;
import com.jeeklee.loft.identity.domain.model.user.GoogleAccount;
import com.jeeklee.loft.identity.domain.model.user.NicknameName;
import com.jeeklee.loft.identity.domain.model.user.User;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import org.springframework.context.annotation.Profile;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * Development/e2e login without Google: {@code POST /api/dev/login {email, name?}} logs in as the Google account
 * {@code dev:<email>} (email verified) through the same {@link GoogleLoginService} and principal type as a real
 * Google login; {@code name} also sets the nickname and, unless {@code avatar=false}, the manifest's default avatar
 * when the account has none (both onboarding steps). CSRF applies as for any POST.
 *
 * <p>Exists only under the {@code dev} and {@code e2e} profiles; production (no profile) has no such bean, so
 * the path is 404 ({@code DevLoginProfileIT}).
 */
@RestController
@Profile({"dev", "e2e"})
public class DevLoginController {

    static final String SUBJECT_PREFIX = "dev:";
    static final String REGISTRATION_ID = "dev";
    private static final Duration TOKEN_LIFETIME = Duration.ofDays(1);

    private final GoogleLoginService logins;
    private final NicknameService nicknames;
    private final AvatarService avatars;
    private final AdminBootstrapProperties bootstrap;
    private final Clock clock;
    private final SecurityContextRepository contexts = new HttpSessionSecurityContextRepository();

    public DevLoginController(
            GoogleLoginService logins,
            NicknameService nicknames,
            AvatarService avatars,
            AdminBootstrapProperties bootstrap,
            Clock clock) {
        this.logins = logins;
        this.nicknames = nicknames;
        this.avatars = avatars;
        this.bootstrap = bootstrap;
        this.clock = clock;
    }

    @PostMapping("/api/dev/login")
    ResponseEntity<Void> login(
            @Valid @RequestBody DevLoginRequest body, HttpServletRequest request, HttpServletResponse response) {
        String email = body.email().strip();
        String subject = SUBJECT_PREFIX + email;
        String name = body.name();
        if (name != null) {
            NicknameName.of(name); // reject a bad name (IDN-001/002) before creating the account
        }
        User user = logins.login(new GoogleAccount(subject, email, true), bootstrap.email());
        if (name != null) {
            user = nicknames.set(user.id(), name);
            if (!Boolean.FALSE.equals(body.avatar()) && user.avatar().isEmpty()) {
                user = avatars.set(user.id(), avatars.defaultAppearance());
            }
        }

        Instant now = clock.instant();
        OidcIdToken idToken = OidcIdToken.withTokenValue("dev-login")
                .subject(subject)
                .claim("email", email)
                .claim("email_verified", true)
                .issuedAt(now)
                .expiresAt(now.plus(TOKEN_LIFETIME))
                .build();
        LoftOidcUser principal = LoftOidcUser.of(user, idToken, null);

        // Session fixation: like the real login, never keep a pre-login session id.
        if (request.getSession(false) != null) {
            request.changeSessionId();
        }
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(
                new OAuth2AuthenticationToken(principal, principal.getAuthorities(), REGISTRATION_ID));
        SecurityContextHolder.setContext(context);
        contexts.saveContext(context, request, response);
        return ResponseEntity.noContent().build();
    }
}
