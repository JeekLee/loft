package com.jeeklee.loft.identity.api.security;

import com.jeeklee.loft.identity.application.repository.UserRepository;
import com.jeeklee.loft.identity.domain.model.user.User;
import com.jeeklee.loft.identity.domain.model.user.UserId;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import java.time.Duration;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.DefaultRedirectStrategy;
import org.springframework.security.web.RedirectStrategy;
import org.springframework.security.web.WebAttributes;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;

/**
 * After login: {@code /onboarding} until the user is onboarded (nickname and avatar), otherwise {@code /}. Always
 * one of these two fixed paths: no saved request, no {@code continue}/{@code redirect} parameter, so a crafted link cannot send
 * a freshly logged-in user elsewhere.
 */
public class LoginSuccessHandler implements AuthenticationSuccessHandler {

    static final String ONBOARDING = "/onboarding";
    static final String HOME = "/";

    private final UserRepository users;
    private final Duration sessionTimeout;
    private final RedirectStrategy redirects = new DefaultRedirectStrategy();

    public LoginSuccessHandler(UserRepository users, Duration sessionTimeout) {
        this.users = users;
        this.sessionTimeout = sessionTimeout;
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
            // The pre-login session was short-lived (ShortLivedAuthorizationRequestRepository); the session id
            // changes on login but keeps that interval, so give it the login lifetime back.
            session.setMaxInactiveInterval((int) sessionTimeout.toSeconds());
        }
        redirects.sendRedirect(request, response, onboarded ? HOME : ONBOARDING);
    }
}
