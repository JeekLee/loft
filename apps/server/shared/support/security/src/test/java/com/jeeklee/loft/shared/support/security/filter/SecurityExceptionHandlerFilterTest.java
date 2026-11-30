package com.jeeklee.loft.shared.support.security.filter;

import static org.assertj.core.api.Assertions.*;

import com.jeeklee.loft.shared.exception.*;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class SecurityExceptionHandlerFilterTest {
    @ParameterizedTest
    @EnumSource(com.jeeklee.loft.shared.support.security.exception.SecurityErrorCode.class)
    void jwtFailuresUseTheExistingErrorWriter(com.jeeklee.loft.shared.support.security.exception.SecurityErrorCode code)
            throws Exception {
        var response = new MockHttpServletResponse();
        var filter = new SecurityExceptionHandlerFilter(
                (res, status, actual, failure) -> {
                    assertThat(actual).isSameAs(code);
                    res.setStatus(status);
                    res.getWriter().write(actual.getCode());
                },
                List.of());
        filter.doFilter(new MockHttpServletRequest(), response, (request, res) -> {
            throw ExceptionCreator.create(code);
        });
        assertThat(response.getStatus()).isEqualTo(code.getType().status());
        assertThat(response.getContentAsString()).isEqualTo(code.getCode());
        assertThat(response.getHeaders("Set-Cookie")).isEmpty();
    }

    @ParameterizedTest
    @EnumSource(ErrorType.class)
    void mapsEveryExceptionTypeAndRunsSideEffectsBeforeWriting(ErrorType type) throws Exception {
        ErrorCode code = new ErrorCode() {
            public String getCode() {
                return "TEST-001";
            }

            public String getMessage() {
                return "failure";
            }

            public ErrorType getType() {
                return type;
            }
        };
        var exception = ExceptionCreator.create(code);
        var observed = new AtomicBoolean();
        var response = new MockHttpServletResponse();
        var filter = new SecurityExceptionHandlerFilter(
                (res, status, actualCode, actualException) -> {
                    assertThat(observed).isTrue();
                    assertThat(actualCode).isSameAs(code);
                    assertThat(actualException).isSameAs(exception);
                    res.setStatus(status);
                    res.getWriter().write(actualCode.getCode());
                },
                List.of((request, failure) -> {
                    assertThat(failure).isSameAs(exception);
                    observed.set(true);
                }));
        filter.doFilter(new MockHttpServletRequest(), response, (req, res) -> {
            throw exception;
        });
        assertThat(response.getStatus()).isEqualTo(type.status());
        assertThat(response.getContentAsString()).isEqualTo("TEST-001");
    }

    @Test
    void unknownAbstractExceptionMapsTo500AndUnexpectedFailuresPropagate() throws Exception {
        var response = new MockHttpServletResponse();
        var filter =
                new SecurityExceptionHandlerFilter((res, status, code, failure) -> res.setStatus(status), List.of());
        filter.doFilter(new MockHttpServletRequest(), response, (req, res) -> {
            throw new AbstractException(CommonErrorCode.FORBIDDEN) {};
        });
        assertThat(response.getStatus()).isEqualTo(500);
        var unexpected = new IllegalStateException("unexpected");
        assertThatThrownBy(() ->
                        filter.doFilter(new MockHttpServletRequest(), new MockHttpServletResponse(), (req, res) -> {
                            throw unexpected;
                        }))
                .isSameAs(unexpected);
    }
}
