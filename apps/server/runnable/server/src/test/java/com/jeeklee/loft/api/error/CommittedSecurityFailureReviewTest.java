package com.jeeklee.loft.api.error;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jeeklee.loft.shared.exception.CommonErrorCode;
import com.jeeklee.loft.shared.exception.ForbiddenException;
import com.jeeklee.loft.shared.support.security.filter.SecurityExceptionHandlerFilter;
import java.time.Clock;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class CommittedSecurityFailureReviewTest {
    @Test
    void newBoundaryPreservesCommittedSuccessAndPropagatesTheOriginalFailure() throws Exception {
        var response = new MockHttpServletResponse();
        var writer = new ErrorResponseWriter(Clock.systemUTC(), new ObjectMapper());
        var boundary = new SecurityExceptionHandlerFilter(writer, List.of());
        var failure = new ForbiddenException(CommonErrorCode.FORBIDDEN);
        org.assertj.core.api.Assertions.assertThatThrownBy(() ->
                        boundary.doFilter(new MockHttpServletRequest(), response, (request, res) -> {
                            res.getOutputStream().write("SUCCESS".getBytes(java.nio.charset.StandardCharsets.UTF_8));
                            res.flushBuffer();
                            throw failure;
                        }))
                .isSameAs(failure);
        assertThat(response.isCommitted()).isTrue();
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentAsString()).isEqualTo("SUCCESS");
    }

    @Test
    void mvcAdviceHandlesControllerExceptionsWithoutReachingTheFilterBoundary() throws Exception {
        var clock = Clock.fixed(java.time.Instant.parse("2026-01-01T00:00:00Z"), java.time.ZoneOffset.UTC);
        var writer = org.mockito.Mockito.mock(com.jeeklee.loft.shared.support.security.spi.SecurityErrorWriter.class);
        var observer =
                org.mockito.Mockito.mock(com.jeeklee.loft.shared.support.security.spi.SecurityExceptionObserver.class);
        var mvc = org.springframework.test.web.servlet.setup.MockMvcBuilders.standaloneSetup(new FailingController())
                .setControllerAdvice(new GlobalExceptionHandler(clock))
                .addFilters(new SecurityExceptionHandlerFilter(writer, List.of(observer)))
                .build();
        var response = mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/failure"))
                .andReturn()
                .getResponse();
        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(new ObjectMapper().readValue(response.getContentAsByteArray(), ErrorResponse.class))
                .isEqualTo(new ErrorResponse("COM-403", "Access denied", "2026-01-01T00:00:00Z"));
        org.mockito.Mockito.verifyNoInteractions(writer, observer);
    }

    @org.springframework.web.bind.annotation.RestController
    static class FailingController {
        @org.springframework.web.bind.annotation.GetMapping("/failure")
        public void fail() {
            throw new ForbiddenException(CommonErrorCode.FORBIDDEN);
        }
    }

    @Test
    void unchangedSpringTranslationStillHandlesAuthenticationAndAuthorization() throws Exception {
        var writer = new ErrorResponseWriter(Clock.systemUTC(), new ObjectMapper());
        var translation = new org.springframework.security.web.access.ExceptionTranslationFilter(
                new com.jeeklee.loft.shared.support.security.handler.ErrorResponseAuthenticationEntryPoint(writer));
        translation.setAccessDeniedHandler(
                new com.jeeklee.loft.shared.support.security.handler.ErrorResponseAccessDeniedHandler(writer));
        var boundary = new SecurityExceptionHandlerFilter(writer, List.of());
        var unauthorized = new MockHttpServletResponse();
        boundary.doFilter(
                new MockHttpServletRequest(),
                unauthorized,
                (req, res) -> translation.doFilter(req, res, (r, s) -> {
                    throw new org.springframework.security.authentication.InsufficientAuthenticationException("login");
                }));
        assertThat(unauthorized.getStatus()).isEqualTo(401);
        assertThat(unauthorized.getContentAsString()).contains("COM-401");
        var forbidden = new MockHttpServletResponse();
        boundary.doFilter(
                new MockHttpServletRequest(),
                forbidden,
                (req, res) -> translation.doFilter(req, res, (r, s) -> {
                    throw new org.springframework.security.access.AccessDeniedException("denied");
                }));
        assertThat(forbidden.getStatus()).isEqualTo(403);
        assertThat(forbidden.getContentAsString()).contains("SEC-001");
    }

    @Test
    void baseWithoutNewBoundaryPropagatesApplicationFailureAfterCommit() throws Exception {
        var response = new MockHttpServletResponse();
        var failure = new ForbiddenException(CommonErrorCode.FORBIDDEN);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> {
                    response.getOutputStream().write("SUCCESS".getBytes(java.nio.charset.StandardCharsets.UTF_8));
                    response.flushBuffer();
                    throw failure;
                })
                .isSameAs(failure);
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentAsString()).isEqualTo("SUCCESS");
    }
}
