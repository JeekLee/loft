package com.jeeklee.loft.api.error;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jeeklee.loft.shared.exception.ErrorCode;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;

/**
 * Writes an {@link ErrorResponse} straight to the servlet response, for errors raised outside MVC
 * dispatch (servlet filters, the security filter chain) where {@code @RestControllerAdvice} never
 * runs.
 */
@Component
@RequiredArgsConstructor
public class ErrorResponseWriter implements com.jeeklee.loft.shared.support.security.spi.SecurityErrorWriter {

    private final Clock clock;
    private final ObjectMapper objectMapper;

    public void write(HttpServletResponse response, ErrorCode errorCode, Exception e) throws IOException {
        write(response, errorCode.getType().status(), errorCode, e);
    }

    @Override
    public void write(HttpServletResponse response, int status, ErrorCode errorCode, Exception e) throws IOException {
        ErrorResponse body = ErrorResponses.logAndBuild(clock, status, errorCode, e);
        response.setStatus(status);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        objectMapper.writeValue(response.getOutputStream(), body);
    }
}
