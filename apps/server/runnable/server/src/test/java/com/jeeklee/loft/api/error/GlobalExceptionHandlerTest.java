package com.jeeklee.loft.api.error;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.spi.ILoggingEvent;
import com.jeeklee.loft.shared.exception.CommonErrorCode;
import com.jeeklee.loft.shared.exception.ErrorCode;
import com.jeeklee.loft.shared.exception.ErrorType;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.test.context.support.WithAnonymousUser;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@WebMvcTest(controllers = GlobalExceptionHandlerTest.ThrowingController.class)
// The handler itself is under test, not the security filter chain: the caller's identity comes from
// @WithMockUser / @WithAnonymousUser (TestSecurityContextHolder), never from a filter.
@AutoConfigureMockMvc(addFilters = false)
// Nested test classes are skipped by component scanning (TestTypeExcludeFilter), so import them.
@Import({GlobalExceptionHandlerTest.ThrowingController.class, GlobalExceptionHandlerTest.FixedClockConfig.class})
class GlobalExceptionHandlerTest {

    private static final String FIXED_TIME = "2026-01-01T00:00:00Z";

    @RegisterExtension
    final ErrorLogCapture logs = new ErrorLogCapture();

    @Autowired
    MockMvc mvc;

    @Test
    void notFound() throws Exception {
        mvc.perform(get("/test/not-found"))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.code").value("COM-404"))
                .andExpect(jsonPath("$.message").value(CommonErrorCode.NOT_FOUND.getMessage()))
                .andExpect(jsonPath("$.timestamp").value(FIXED_TIME));
        assertWarnWithoutStackTrace("COM-404");
    }

    @Test
    void multipartOverTheContainerLimitIs413() throws Exception {
        mvc.perform(get("/test/too-large"))
                .andExpect(status().isPayloadTooLarge())
                .andExpect(jsonPath("$.code").value("COM-413"))
                .andExpect(jsonPath("$.message").value(CommonErrorCode.PAYLOAD_TOO_LARGE.getMessage()));
        assertWarnWithoutStackTrace("COM-413");
    }

    @Test
    void validationFailure() throws Exception {
        mvc.perform(post("/test/validated")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COM-400"))
                .andExpect(jsonPath("$.timestamp").value(FIXED_TIME));
    }

    @Test
    void queryParameterOfTheWrongTypeIs400() throws Exception {
        mvc.perform(get("/test/typed").param("limit", "x"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COM-400"));
    }

    @Test
    void tooManyRequestsCarriesRetryAfterRoundedUp() throws Exception {
        mvc.perform(get("/test/too-many"))
                .andExpect(status().isTooManyRequests())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header()
                        .string("Retry-After", "2"))
                .andExpect(jsonPath("$.code").value("COM-429"));
        // Refused calls can come in floods: never a warn (or error) line per call.
        assertThat(logs.events()).noneMatch(event -> event.getLevel().isGreaterOrEqual(Level.WARN));
    }

    @Test
    void unreadableBody() throws Exception {
        mvc.perform(post("/test/validated")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{not json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COM-400"));
    }

    @Test
    void unknownPathKeepsFrameworkStatus() throws Exception {
        mvc.perform(get("/test/missing"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("COM-404"));
    }

    @Test
    void unsupportedMethodKeepsFrameworkStatus() throws Exception {
        mvc.perform(post("/test/boom"))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.code").value("COM-400"));
    }

    @Test
    void authenticationExceptionIs401() throws Exception {
        mvc.perform(get("/test/unauthenticated"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.code").value("COM-401"))
                .andExpect(jsonPath("$.message").value(CommonErrorCode.UNAUTHENTICATED.getMessage()))
                .andExpect(jsonPath("$.timestamp").value(FIXED_TIME));
        assertWarnWithoutStackTrace("COM-401");
    }

    @Test
    @WithMockUser
    void accessDeniedExceptionIs403() throws Exception {
        mvc.perform(get("/test/denied"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("COM-403"))
                .andExpect(jsonPath("$.message").value(CommonErrorCode.FORBIDDEN.getMessage()))
                .andExpect(jsonPath("$.timestamp").value(FIXED_TIME));
        assertWarnWithoutStackTrace("COM-403");
    }

    /** Method security denying an anonymous caller means "log in", not "forbidden" (M0 final review). */
    @Test
    @WithAnonymousUser
    void accessDeniedForAnonymousIs401() throws Exception {
        mvc.perform(get("/test/denied"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("COM-401"))
                .andExpect(jsonPath("$.message").value(CommonErrorCode.UNAUTHENTICATED.getMessage()))
                .andExpect(jsonPath("$.timestamp").value(FIXED_TIME));
        assertWarnWithoutStackTrace("COM-401");
    }

    @Test
    void accessDeniedWithoutAnyAuthenticationIs401() throws Exception {
        mvc.perform(get("/test/denied"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("COM-401"));
    }

    @Test
    void customInternalCodeStillHidesMessage() throws Exception {
        mvc.perform(get("/test/internal"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("TST-500"))
                .andExpect(jsonPath("$.message").value("Unexpected server error"));
        assertErrorWithStackTrace("TST-500");
    }

    @Test
    void unexpectedRuntime() throws Exception {
        mvc.perform(get("/test/boom"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("COM-500"))
                .andExpect(jsonPath("$.message").value("Unexpected server error"))
                .andExpect(jsonPath("$.timestamp").value(FIXED_TIME))
                .andExpect(content().string(not(containsString("secret"))))
                .andExpect(content().string(not(containsString("at com.jeeklee"))));
        assertErrorWithStackTrace("COM-500");
    }

    private void assertWarnWithoutStackTrace(String code) {
        ILoggingEvent event = logs.single();
        assertThat(event.getLevel()).isEqualTo(Level.WARN);
        assertThat(event.getFormattedMessage()).startsWith(code);
        assertThat(ErrorLogCapture.hasStackTrace(event)).isFalse();
    }

    private void assertErrorWithStackTrace(String code) {
        ILoggingEvent event = logs.single();
        assertThat(event.getLevel()).isEqualTo(Level.ERROR);
        assertThat(event.getFormattedMessage()).startsWith(code);
        assertThat(ErrorLogCapture.hasStackTrace(event)).isTrue();
    }

    enum TestErrorCode implements ErrorCode {
        LEAKY("TST-500", "pool exhausted at db-host:5432", ErrorType.INTERNAL);

        private final String code;
        private final String message;
        private final ErrorType type;

        TestErrorCode(String code, String message, ErrorType type) {
            this.code = code;
            this.message = message;
            this.type = type;
        }

        @Override
        public String getCode() {
            return code;
        }

        @Override
        public String getMessage() {
            return message;
        }

        @Override
        public ErrorType getType() {
            return type;
        }
    }

    record NameRequest(@NotBlank String name) {}

    @RestController
    static class ThrowingController {

        @GetMapping("/test/typed")
        String typed(@org.springframework.web.bind.annotation.RequestParam("limit") int limit) {
            return "limit " + limit;
        }

        @GetMapping("/test/too-many")
        String tooMany() {
            throw ExceptionCreator.tooManyRequests(
                    CommonErrorCode.TOO_MANY_REQUESTS, java.time.Duration.ofMillis(1_001));
        }

        @GetMapping("/test/too-large")
        void tooLarge() {
            throw new org.springframework.web.multipart.MaxUploadSizeExceededException(21L * 1024 * 1024);
        }

        @GetMapping("/test/not-found")
        String notFound() {
            throw ExceptionCreator.create(CommonErrorCode.NOT_FOUND);
        }

        @PostMapping("/test/validated")
        String validated(@Valid @RequestBody NameRequest request) {
            return request.name();
        }

        @GetMapping("/test/unauthenticated")
        String unauthenticated() {
            throw new BadCredentialsException("no session");
        }

        @GetMapping("/test/denied")
        String denied() {
            throw new AccessDeniedException("not the studio owner");
        }

        @GetMapping("/test/internal")
        String internal() {
            throw ExceptionCreator.create(TestErrorCode.LEAKY);
        }

        @GetMapping("/test/boom")
        String boom() {
            throw new RuntimeException("db password=secret");
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class FixedClockConfig {

        @Bean
        Clock clock() {
            return Clock.fixed(Instant.parse(FIXED_TIME), ZoneOffset.UTC);
        }
    }
}
