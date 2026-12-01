package com.jeeklee.loft.identity.api.auth;

import com.jeeklee.loft.identity.application.service.*;
import jakarta.servlet.http.*;
import java.io.IOException;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;
import org.springframework.security.web.csrf.CsrfTokenRepository;

@RequiredArgsConstructor
public class LoginSuccessHandler implements AuthenticationSuccessHandler {
    private final AccountPresentationService accounts;
    private final TokenIssuance issuance;
    private final AuthCookieOutput output;
    private final CsrfTokenRepository csrf;

    @Override
    public void onAuthenticationSuccess(
            HttpServletRequest request, HttpServletResponse response, Authentication authentication)
            throws IOException {
        String user = authentication.getName();
        output.oauthFinished(response);
        final boolean onboarded;
        try {
            onboarded = accounts.getUser(user).onboarded();
            if (onboarded) output.formal(response, issuance.issue(user));
            else output.temporary(response, issuance.temporary(user));
        } catch (RuntimeException failure) {
            request.setAttribute("loft.oauthResult", "DEPENDENCY_ERROR");
            response.setHeader("Cache-Control", "no-store");
            LoginRedirects.send(response, "/login?error=temporarily_unavailable");
            return;
        }
        csrf.saveToken(csrf.generateToken(request), request, response);
        LoginRedirects.send(response, onboarded ? "/" : "/onboarding");
    }
}
