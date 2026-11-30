package com.jeeklee.loft.identity.api.auth;

import com.jeeklee.loft.identity.application.enums.AuthErrorCode;
import com.jeeklee.loft.identity.application.service.TokenIssuance;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import com.jeeklee.loft.shared.support.security.utils.CookieUtil;
import jakarta.servlet.http.*;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
public class AuthController implements AuthApi {
    private final TokenIssuance tokenIssuance;
    private final AuthCookieOutput authCookieOutput;
    private final CookieUtil cookieUtil;
    private final CsrfTokenRepository csrfTokenRepository;
    private final LoginLogout loginLogout;
    private final java.util.List<LoginLogoutListener> loginLogoutListeners;

    @Override
    public ResponseEntity<Void> getCsrf(HttpServletRequest request, HttpServletResponse response) {
        csrfTokenRepository.loadDeferredToken(request, response).get();
        response.setHeader("Cache-Control", "no-store");
        return ResponseEntity.noContent().build();
    }

    @Override
    public ResponseEntity<Void> refreshAuth(HttpServletRequest request, HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-store");
        String token = refresh(request);
        if (token == null) throw ExceptionCreator.create(AuthErrorCode.REFRESH_INVALID);
        authCookieOutput.formal(response, tokenIssuance.refresh(token));
        return ResponseEntity.noContent().build();
    }

    @Override
    public ResponseEntity<Void> logout(HttpServletRequest request, HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-store");
        try {
            String token = refresh(request);
            if (token != null) {
                String family = tokenIssuance.logout(token);
                loginLogoutListeners.forEach(listener -> listener.onLogout(family));
            }
        } catch (com.jeeklee.loft.shared.exception.AbstractException failure) {
            if (failure.errorCode() == AuthErrorCode.REFRESH_INVALID
                    || failure.errorCode() == AuthErrorCode.REFRESH_REUSED) loginLogout.cleanup(request, response);
            throw failure;
        }
        loginLogout.cleanup(request, response);
        return ResponseEntity.noContent().build();
    }

    private @org.jspecify.annotations.Nullable String refresh(HttpServletRequest request) {
        try {
            return cookieUtil.read(request, "REFRESH");
        } catch (IllegalArgumentException ignored) {
            throw ExceptionCreator.create(AuthErrorCode.REFRESH_INVALID);
        }
    }
}
