package dev.jeeklee.loft.identity.api.security;

import dev.jeeklee.loft.identity.application.repository.UserRepository;
import dev.jeeklee.loft.identity.domain.model.User;
import dev.jeeklee.loft.identity.domain.model.UserId;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.DefaultRedirectStrategy;
import org.springframework.security.web.RedirectStrategy;
import org.springframework.security.web.WebAttributes;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;

/**
 * After login: {@code /onboarding} until the user has a nickname, otherwise {@code /}. Always one of these two
 * fixed paths: no saved request, no {@code continue}/{@code redirect} parameter, so a crafted link cannot send
 * a freshly logged-in user elsewhere.
 */
public class LoginSuccessHandler implements AuthenticationSuccessHandler {

    static final String ONBOARDING = "/onboarding";
    static final String HOME = "/";

    private final UserRepository users;
    private final RedirectStrategy redirects = new DefaultRedirectStrategy();

    public LoginSuccessHandler(UserRepository users) {
        this.users = users;
    }

    @Override
    public void onAuthenticationSuccess(
            HttpServletRequest request, HttpServletResponse response, Authentication authentication)
            throws IOException {
        boolean onboarded = users.findById(new UserId(authentication.getName()))
                .map(User::onboarded)
                .orElse(false);
        HttpSession session = request.getSession(false);
        if (session != null) {
            session.removeAttribute(WebAttributes.AUTHENTICATION_EXCEPTION);
        }
        redirects.sendRedirect(request, response, onboarded ? HOME : ONBOARDING);
    }
}
