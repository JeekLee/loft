package com.jeeklee.loft.shared.support.security.handler;

import com.jeeklee.loft.shared.exception.AbstractException;
import com.jeeklee.loft.shared.exception.CommonErrorCode;
import com.jeeklee.loft.shared.exception.ErrorCode;
import com.jeeklee.loft.shared.support.security.spi.SecurityErrorWriter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.stereotype.Component;

/**
 * Request denied by the security filter chain (authorization rule, CSRF failure): {@code 403
 * COM-403} as an {@code ErrorResponse} instead of Spring Security's empty 403. A filter that denies for a
 * domain reason passes an {@link AbstractException} as the cause and its code is used instead (e.g. {@code
 * IDN-004} from the identity onboarding guard).
 *
 * <p>Wired by {@code identity.api.security.SecurityConfig}.
 */
@Component
@RequiredArgsConstructor
public class ErrorResponseAccessDeniedHandler implements AccessDeniedHandler {

    private final SecurityErrorWriter securityErrorWriter;

    @Override
    public void handle(
            HttpServletRequest request, HttpServletResponse response, AccessDeniedException accessDeniedException)
            throws IOException {
        ErrorCode errorCode = accessDeniedException.getCause() instanceof AbstractException cause
                ? cause.errorCode()
                : CommonErrorCode.FORBIDDEN;
        securityErrorWriter.write(response, errorCode, accessDeniedException);
    }
}
