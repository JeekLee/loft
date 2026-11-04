package dev.jeeklee.loft.identity.api.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.regex.Pattern;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.web.DefaultRedirectStrategy;
import org.springframework.security.web.RedirectStrategy;
import org.springframework.security.web.authentication.AuthenticationFailureHandler;

/**
 * Login failed or was cancelled: back to the SPA's {@code /login?error=<code>} (R16). {@code <code>} is the
 * OAuth2 error code (e.g. {@code access_denied}: the user cancelled, or is not a test user while the Google app
 * is in Testing) and only when it matches {@code ^[a-z_]{1,64}$}; otherwise bare {@code /login?error}. The
 * error description and any other provider- or user-supplied text are never echoed in the redirect.
 *
 * <p>Every failure is logged at warn (I2): exception class, OAuth2 error code, description, message and cause,
 * each sanitized to one printable line and truncated. No stack trace, so nothing beyond these messages (which
 * Spring and Google keep free of tokens and secrets) reaches the log.
 */
@Slf4j
public class LoginFailureHandler implements AuthenticationFailureHandler {

    static final String LOGIN_ERROR = "/login?error";
    private static final Pattern SAFE_CODE = Pattern.compile("[a-z_]{1,64}");

    private static final int MAX_LOGGED_CHARS = 200;

    private final RedirectStrategy redirects = new DefaultRedirectStrategy();

    /** One line, printable characters only, at most {@value #MAX_LOGGED_CHARS} characters. */
    static String sanitize(@Nullable String text) {
        if (text == null) {
            return "-";
        }
        String oneLine = text.replaceAll("\\p{Cntrl}", "?");
        return oneLine.length() <= MAX_LOGGED_CHARS ? oneLine : oneLine.substring(0, MAX_LOGGED_CHARS) + "…";
    }

    @Override
    public void onAuthenticationFailure(
            HttpServletRequest request, HttpServletResponse response, AuthenticationException exception)
            throws IOException {
        String target = LOGIN_ERROR;
        String code = null;
        String description = null;
        if (exception instanceof OAuth2AuthenticationException oauth2) {
            code = oauth2.getError().getErrorCode();
            description = oauth2.getError().getDescription();
            if (code != null && SAFE_CODE.matcher(code).matches()) {
                target = LOGIN_ERROR + "=" + code;
            }
        }
        Throwable cause = exception.getCause();
        // No stack trace and no token values: provider and Spring messages are logged sanitized and truncated.
        log.warn(
                "Login failed: {} code={} description={} message={} cause={} → {}",
                exception.getClass().getSimpleName(),
                sanitize(code),
                sanitize(description),
                sanitize(exception.getMessage()),
                cause == null ? "none" : cause.getClass().getName() + ": " + sanitize(cause.getMessage()),
                target);
        redirects.sendRedirect(request, response, target);
    }
}
