package com.jeeklee.loft.shared.support.security.handler;

import com.jeeklee.loft.shared.exception.CommonErrorCode;
import com.jeeklee.loft.shared.support.security.spi.SecurityErrorWriter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.stereotype.Component;

/** Spring authorization and CSRF failures use the standard COM-403 response. */
@Component
@RequiredArgsConstructor
public class ErrorResponseAccessDeniedHandler implements AccessDeniedHandler {

    private final SecurityErrorWriter securityErrorWriter;

    @Override
    public void handle(
            HttpServletRequest request, HttpServletResponse response, AccessDeniedException accessDeniedException)
            throws IOException {
        securityErrorWriter.write(
                response,
                accessDeniedException instanceof org.springframework.security.web.csrf.CsrfException
                        ? CommonErrorCode.FORBIDDEN
                        : com.jeeklee.loft.shared.support.security.exception.SecurityErrorCode.PERMISSION_REQUIRED,
                accessDeniedException);
    }
}
