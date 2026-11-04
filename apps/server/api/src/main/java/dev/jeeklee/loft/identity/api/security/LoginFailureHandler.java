package dev.jeeklee.loft.identity.api.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.regex.Pattern;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.web.DefaultRedirectStrategy;
import org.springframework.security.web.RedirectStrategy;
import org.springframework.security.web.authentication.AuthenticationFailureHandler;

/**
 * Login failed or was cancelled: back to the SPA's {@code /login?error=<code>} (R16). {@code <code>} is the
 * OAuth2 error code (e.g. {@code access_denied}: the user cancelled, or is not a test user while the Google app
 * is in Testing) and only when it matches {@code ^[a-z_]{1,64}$}; otherwise bare {@code /login?error}. The
 * error description and any other provider- or user-supplied text are never echoed.
 */
@Slf4j
public class LoginFailureHandler implements AuthenticationFailureHandler {

    static final String LOGIN_ERROR = "/login?error";
    private static final Pattern SAFE_CODE = Pattern.compile("[a-z_]{1,64}");

    private final RedirectStrategy redirects = new DefaultRedirectStrategy();

    @Override
    public void onAuthenticationFailure(
            HttpServletRequest request, HttpServletResponse response, AuthenticationException exception)
            throws IOException {
        String target = LOGIN_ERROR;
        if (exception instanceof OAuth2AuthenticationException oauth2) {
            String code = oauth2.getError().getErrorCode();
            if (code != null && SAFE_CODE.matcher(code).matches()) {
                target = LOGIN_ERROR + "=" + code;
            }
        }
        log.warn("Login failed: {}", target);
        redirects.sendRedirect(request, response, target);
    }
}
