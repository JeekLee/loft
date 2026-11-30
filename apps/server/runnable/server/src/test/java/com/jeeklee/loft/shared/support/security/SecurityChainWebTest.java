package com.jeeklee.loft.shared.support.security;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.jeeklee.loft.api.LoftApplication;
import com.jeeklee.loft.api.error.ErrorResponseWriter;
import com.jeeklee.loft.identity.api.auth.IdentityLoginConfig;
import com.jeeklee.loft.identity.api.dev.DevLoginController;
import com.jeeklee.loft.identity.api.support.IdentityTestConfig;
import com.jeeklee.loft.shared.support.security.handler.*;
import jakarta.servlet.http.Cookie;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.web.FilterChainProxy;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.*;

/** Production JWT filter chain and real token issuance over isolated in-memory identity ports. */
@WebMvcTest(controllers = {DevLoginController.class, SecurityChainWebTest.ProbeController.class})
@ContextConfiguration(classes = LoftApplication.class)
@Import({
    SecurityChainWebTest.ProbeController.class,
    IdentityLoginConfig.class,
    IdentityTestConfig.class,
    ErrorResponseWriter.class,
    ErrorResponseAuthenticationEntryPoint.class,
    ErrorResponseAccessDeniedHandler.class
})
@ActiveProfiles("dev")
class SecurityChainWebTest {
    @Autowired
    MockMvc mvc;

    @Autowired
    FilterChainProxy securityFilterChain;

    static final AtomicInteger calls = new AtomicInteger();

    @Test
    void statelessJwtOrderAndNoLogoutFilter() {
        var filters = securityFilterChain.getFilters("/api/me").stream()
                .map(Object::getClass)
                .toList();
        assertThat(filters)
                .containsSubsequence(
                        com.jeeklee.loft.shared.support.security.filter.SecurityExceptionHandlerFilter.class,
                        org.springframework.security.web.context.SecurityContextHolderFilter.class,
                        com.jeeklee.loft.shared.support.security.filter.JwtAuthenticationFilter.class,
                        org.springframework.security.web.csrf.CsrfFilter.class,
                        org.springframework.security.web.access.intercept.AuthorizationFilter.class);
        assertThat(filters).doesNotContain(org.springframework.security.web.authentication.logout.LogoutFilter.class);
    }

    @Test
    void anonymousBootstrapDoesNotCreateASessionOrAuthCookie() throws Exception {
        var result = mvc.perform(get("/api/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("COM-401"))
                .andExpect(cookie().exists("XSRF-TOKEN"))
                .andReturn();
        assertThat(result.getRequest().getSession(false)).isNull();
        assertThat(result.getResponse().getCookies())
                .noneMatch(cookie -> cookie.getName().startsWith("LOFT_"));
    }

    @ParameterizedTest
    @CsvSource({
        "GET,/api/me,200",
        "PUT,/api/me/nickname,200",
        "PUT,/api/me/avatar,200",
        "DELETE,/api/me,403",
        "GET,/api/probe,403",
        "GET,/ws,403",
        "POST,/api/voice/token,403",
        "GET,/api/me/nickname,403",
        "PUT,/api/me,403",
        "PUT,/api/me/avatar/extra,403"
    })
    void tempAllowlistIsExactByMethodAndPath(String method, String path, int expected) throws Exception {
        var result = mvc.perform(
                        request(org.springframework.http.HttpMethod.valueOf(method), path)
                                .cookie(login())
                                .with(org.springframework.security.test.web.servlet.request
                                        .SecurityMockMvcRequestPostProcessors.csrf()
                                        .asHeader()))
                .andReturn();
        assertThat(result.getResponse().getStatus()).isEqualTo(expected);
        if (expected == 403)
            assertThat(result.getResponse().getContentAsString()).contains("SEC-001");
        assertThat(result.getRequest().getSession(false)).isNull();
    }

    @Test
    void missingAccessWithRefreshStopsBeforeControllerAndMarksOnlySafeRecovery() throws Exception {
        int before = calls.get();
        mvc.perform(get("/api/probe").cookie(new Cookie("LOFT_REFRESH", "untrusted-opaque")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("SEC-901"))
                .andExpect(header().string("X-Loft-Auth-Failure", "pre-controller"));
        assertThat(calls.get()).isEqualTo(before);
        mvc.perform(get("/api/probe").cookie(new Cookie("LOFT_ACCESS", "invalid")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("SEC-902"))
                .andExpect(header().doesNotExist("X-Loft-Auth-Failure"));
    }

    @Test
    void csrfRemainsCom403AndGoogleStartHasPkceWithoutSession() throws Exception {
        mvc.perform(post("/api/logout"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("COM-403"));
        var result = mvc.perform(get("/oauth2/authorization/google"))
                .andExpect(status().is3xxRedirection())
                .andExpect(cookie().exists("LOFT_OAUTH"))
                .andReturn();
        assertThat(result.getRequest().getSession(false)).isNull();
        assertThat(result.getResponse().getRedirectedUrl()).contains("code_challenge_method=S256", "nonce=");
    }

    private Cookie[] login() throws Exception {
        var result = mvc.perform(
                        post("/api/dev/login")
                                .with(org.springframework.security.test.web.servlet.request
                                        .SecurityMockMvcRequestPostProcessors.csrf()
                                        .asHeader())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"email\":\"temp@example.com\"}"))
                .andExpect(status().isNoContent())
                .andReturn();
        assertThat(result.getRequest().getSession(false)).isNull();
        return java.util.Arrays.stream(result.getResponse().getCookies())
                .filter(cookie -> cookie.getMaxAge() != 0)
                .toArray(Cookie[]::new);
    }

    @RestController
    static class ProbeController {
        @GetMapping({"/api/me", "/api/probe"})
        String get() {
            calls.incrementAndGet();
            return "ok";
        }

        @PutMapping({"/api/me/nickname", "/api/me/avatar"})
        String put() {
            calls.incrementAndGet();
            return "ok";
        }
    }
}
