package com.jeeklee.loft.identity.api.dev;

import com.jeeklee.loft.identity.api.config.AdminBootstrapProperties;
import com.jeeklee.loft.identity.application.dto.UserData;
import com.jeeklee.loft.identity.application.service.AvatarService;
import com.jeeklee.loft.identity.application.service.GoogleLoginPresentationService;
import com.jeeklee.loft.identity.application.service.NicknameService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import java.time.Clock;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * Development/e2e login without Google: {@code POST /api/dev/login {email, name?}} logs in as the Google account
 * {@code dev:<email>} (email verified) through the same {@link GoogleLoginPresentationService} and principal type as a real
 * Google login; {@code name} also sets the nickname and, unless {@code avatar=false}, the manifest's default avatar
 * when the account has none (both onboarding steps). CSRF applies as for any POST.
 *
 * <p>Exists only under the {@code dev} and {@code e2e} profiles; production (no profile) has no such bean, so
 * the path is 404 ({@code DevLoginProfileIT}).
 */
@RestController
@Profile({"dev", "e2e"})
@RequiredArgsConstructor
public class DevLoginController {

    static final String SUBJECT_PREFIX = "dev:";
    static final String REGISTRATION_ID = "dev";

    private final GoogleLoginPresentationService googleLoginPresentationService;
    private final NicknameService nicknameService;
    private final AvatarService avatarService;
    private final AdminBootstrapProperties adminBootstrapProperties;
    private final Clock clock;
    private final com.jeeklee.loft.identity.application.service.TokenIssuance tokenIssuance;
    private final com.jeeklee.loft.identity.api.auth.AuthCookieOutput authCookieOutput;
    private final org.springframework.security.web.csrf.CsrfTokenRepository csrfTokenRepository;

    @PostMapping("/api/dev/login")
    ResponseEntity<Void> login(
            @Valid @RequestBody DevLoginRequest body, HttpServletRequest request, HttpServletResponse response) {
        String email = body.email().strip();
        String subject = SUBJECT_PREFIX + email;
        String name = body.name();
        if (name != null) {
            NicknameService.validate(name); // reject a bad name (IDN-001/002) before creating the account
        }
        UserData user =
                googleLoginPresentationService.loginAccount(subject, email, true, adminBootstrapProperties.email());
        if (name != null) {
            user = nicknameService.setNickname(user.id(), name);
            if (!Boolean.FALSE.equals(body.avatar()) && user.avatar() == null) {
                user = avatarService.setAvatar(user.id(), avatarService.defaultAvatar());
            }
        }

        if (user.onboarded()) authCookieOutput.formal(response, tokenIssuance.issue(user.id()));
        else authCookieOutput.temporary(response, tokenIssuance.temporary(user.id()));
        csrfTokenRepository.saveToken(csrfTokenRepository.generateToken(request), request, response);
        return ResponseEntity.noContent().build();
    }
}
