package dev.jeeklee.loft.api.error;

import dev.jeeklee.loft.shared.exception.CommonErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.stereotype.Component;

/**
 * Request denied by the security filter chain (authorization rule, CSRF failure): {@code 403
 * COM-403} as an {@link ErrorResponse} instead of Spring Security's empty 403.
 *
 * <p>M1 wires it in its {@code SecurityFilterChain}: {@code http.exceptionHandling(e ->
 * e.accessDeniedHandler(handler))}.
 */
@Component
@RequiredArgsConstructor
public class ErrorResponseAccessDeniedHandler implements AccessDeniedHandler {

    private final ErrorResponseWriter writer;

    @Override
    public void handle(
            HttpServletRequest request, HttpServletResponse response, AccessDeniedException accessDeniedException)
            throws IOException {
        writer.write(response, CommonErrorCode.FORBIDDEN, accessDeniedException);
    }
}
