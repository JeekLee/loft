package com.jeeklee.loft.api.error;

import static org.assertj.core.api.Assertions.assertThat;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.spi.ILoggingEvent;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jeeklee.loft.shared.exception.ErrorCode;
import com.jeeklee.loft.shared.exception.ErrorType;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import com.jeeklee.loft.shared.support.security.handler.ErrorResponseAccessDeniedHandler;
import com.jeeklee.loft.shared.support.security.handler.ErrorResponseAuthenticationEntryPoint;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.InsufficientAuthenticationException;
import org.springframework.security.web.csrf.DefaultCsrfToken;
import org.springframework.security.web.csrf.InvalidCsrfTokenException;

/** Filter-chain errors (never reach the controller advice) still produce the unified body. */
class SecurityErrorHandlersTest {

    private static final String FIXED_TIME = "2026-01-01T00:00:00Z";

    @RegisterExtension
    final ErrorLogCapture logs = new ErrorLogCapture();

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final ErrorResponseWriter writer =
            new ErrorResponseWriter(Clock.fixed(Instant.parse(FIXED_TIME), ZoneOffset.UTC), objectMapper);

    @Test
    void entryPointWrites401ErrorResponseInsteadOfRedirect() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();

        new ErrorResponseAuthenticationEntryPoint(writer)
                .commence(
                        new MockHttpServletRequest("GET", "/api/me"),
                        response,
                        new InsufficientAuthenticationException("Full authentication is required"));

        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(response.getRedirectedUrl()).isNull();
        assertThat(response.getContentType()).startsWith("application/json");
        assertThat(body(response)).isEqualTo(new ErrorResponse("COM-401", "Authentication required", FIXED_TIME));
        assertWarn("COM-401");
    }

    @Test
    void accessDeniedHandlerWrites403ErrorResponse() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();

        new ErrorResponseAccessDeniedHandler(writer)
                .handle(
                        new MockHttpServletRequest("POST", "/api/studios"),
                        response,
                        new InvalidCsrfTokenException(
                                new DefaultCsrfToken("X-XSRF-TOKEN", "_csrf", "private-csrf-expected"),
                                "private-csrf-submitted"));

        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(body(response)).isEqualTo(new ErrorResponse("COM-403", "Access denied", FIXED_TIME));
        assertWarn("COM-403");
        assertThat(logs.single().getFormattedMessage()).doesNotContain("private-csrf");
    }

    @Test
    void accessDeniedHandlerHidesExceptionMessageFromBody() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();

        new ErrorResponseAccessDeniedHandler(writer)
                .handle(new MockHttpServletRequest(), response, new AccessDeniedException("role ADMIN missing"));

        assertThat(response.getContentAsString()).doesNotContain("ADMIN");
    }

    /** Custom filters throw the application exception directly, retaining the common body and logging. */
    @Test
    void exceptionHandlerFilterUsesTheApplicationCode() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();

        new com.jeeklee.loft.shared.support.security.filter.SecurityExceptionHandlerFilter(writer, java.util.List.of())
                .doFilter(new MockHttpServletRequest("GET", "/api/rooms"), response, (request, res) -> {
                    throw ExceptionCreator.create(TestCode.NOT_YET);
                });

        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(body(response)).isEqualTo(new ErrorResponse("TST-403", "Finish setup first", FIXED_TIME));
        assertWarn("TST-403");
    }

    @Test
    void springAccessDeniedNeverSmugglesAnApplicationCause() throws Exception {
        var response = new MockHttpServletResponse();
        new ErrorResponseAccessDeniedHandler(writer)
                .handle(
                        new MockHttpServletRequest(),
                        response,
                        new AccessDeniedException("denied", ExceptionCreator.create(TestCode.NOT_YET)));
        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(body(response)).isEqualTo(new ErrorResponse("SEC-001", "Permission required", FIXED_TIME));
        assertWarn("SEC-001");
    }

    enum TestCode implements ErrorCode {
        NOT_YET;

        @Override
        public String getCode() {
            return "TST-403";
        }

        @Override
        public String getMessage() {
            return "Finish setup first";
        }

        @Override
        public ErrorType getType() {
            return ErrorType.FORBIDDEN;
        }
    }

    private ErrorResponse body(MockHttpServletResponse response) throws Exception {
        return objectMapper.readValue(response.getContentAsByteArray(), ErrorResponse.class);
    }

    private void assertWarn(String code) {
        ILoggingEvent event = logs.single();
        assertThat(event.getLevel()).isEqualTo(Level.WARN);
        assertThat(event.getFormattedMessage()).startsWith(code);
        assertThat(ErrorLogCapture.hasStackTrace(event)).isFalse();
    }
}
