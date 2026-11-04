package dev.jeeklee.loft.api.error;

import dev.jeeklee.loft.shared.exception.CommonErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.stereotype.Component;

/**
 * Unauthenticated request rejected by the security filter chain: {@code 401 COM-401} as an {@link
 * ErrorResponse}, never a redirect to the login page.
 *
 * <p>M1 wires it for the API in its {@code SecurityFilterChain}: {@code
 * http.exceptionHandling(e -> e.defaultAuthenticationEntryPointFor(entryPoint,
 * PathPatternRequestMatcher.withDefaults().matcher("/api/**")))}.
 */
@Component
@RequiredArgsConstructor
public class ErrorResponseAuthenticationEntryPoint implements AuthenticationEntryPoint {

    private final ErrorResponseWriter writer;

    @Override
    public void commence(
            HttpServletRequest request, HttpServletResponse response, AuthenticationException authException)
            throws IOException {
        writer.write(response, CommonErrorCode.UNAUTHENTICATED, authException);
    }
}
