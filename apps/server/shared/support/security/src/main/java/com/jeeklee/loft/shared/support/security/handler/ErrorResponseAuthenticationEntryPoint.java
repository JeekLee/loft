package com.jeeklee.loft.shared.support.security.handler;

import com.jeeklee.loft.shared.exception.CommonErrorCode;
import com.jeeklee.loft.shared.support.security.spi.SecurityErrorWriter;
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
 * <p>Wired by {@code shared.support.security.config.SecurityConfig} as the chain's only entry point (the SPA's
 * screens are not served by Spring, so no request ever wants a login-page redirect).
 */
@Component
@RequiredArgsConstructor
public class ErrorResponseAuthenticationEntryPoint implements AuthenticationEntryPoint {

    private final SecurityErrorWriter securityErrorWriter;

    @Override
    public void commence(
            HttpServletRequest request, HttpServletResponse response, AuthenticationException authException)
            throws IOException {
        securityErrorWriter.write(response, CommonErrorCode.UNAUTHENTICATED, authException);
    }
}
