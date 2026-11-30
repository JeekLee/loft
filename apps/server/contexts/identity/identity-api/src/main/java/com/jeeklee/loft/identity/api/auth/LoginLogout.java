package com.jeeklee.loft.identity.api.auth;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.stereotype.Component;

/** Browser cleanup only; family revocation must finish before reporting a successful logout. */
@Component
@RequiredArgsConstructor
public class LoginLogout {
    private final AuthCookieOutput authCookieOutput;
    private final CsrfTokenRepository csrfTokenRepository;

    public void cleanup(HttpServletRequest request, HttpServletResponse response) {
        authCookieOutput.logout(response);
        csrfTokenRepository.saveToken(csrfTokenRepository.generateToken(request), request, response);
    }
}
