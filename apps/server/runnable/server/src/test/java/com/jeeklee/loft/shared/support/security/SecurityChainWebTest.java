package com.jeeklee.loft.shared.support.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jeeklee.loft.api.LoftApplication;
import com.jeeklee.loft.api.error.ErrorResponseWriter;
import com.jeeklee.loft.identity.api.dev.DevLoginController;
import com.jeeklee.loft.identity.api.security.IdentityAuthorityVerifier;
import com.jeeklee.loft.identity.api.security.IdentityLoginConfig;
import com.jeeklee.loft.identity.api.support.IdentityFixtures;
import com.jeeklee.loft.identity.api.support.IdentityTestConfig;
import com.jeeklee.loft.identity.api.support.InMemoryUserRepository;
import com.jeeklee.loft.identity.domain.model.user.Role;
import com.jeeklee.loft.identity.domain.model.user.User;
import com.jeeklee.loft.shared.support.security.handler.ErrorResponseAccessDeniedHandler;
import com.jeeklee.loft.shared.support.security.handler.ErrorResponseAuthenticationEntryPoint;
import jakarta.servlet.http.Cookie;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The real {@link IdentityLoginConfig} chain (CSRF, entry point, onboarding guard, logout, dev login) over in-memory
 * identity use cases. Runs without a database; the full-context version is {@code SecurityConfigIT}.
 */
@WebMvcTest(controllers = {DevLoginController.class, SecurityChainWebTest.ProbeController.class})
// LoftApplication is not in a parent package of identity.*; name it (slice filters still apply to its scan).
@ContextConfiguration(classes = LoftApplication.class)
@Import({
    com.jeeklee.loft.bulletin.api.controller.AdminNoticeController.class,
    IdentityLoginConfig.class,
    com.jeeklee.loft.shared.support.security.config.SecuritySupportConfig.class,
    com.jeeklee.loft.shared.support.security.annotation.RequireAuthorityAspect.class,
    IdentityAuthorityVerifier.class,
    SecurityChainWebTest.AopConfig.class,
    SecurityChainWebTest.AdminProbeController.class,
    IdentityTestConfig.class,
    SecurityChainWebTest.ProbeController.class,
    ErrorResponseWriter.class,
    ErrorResponseAuthenticationEntryPoint.class,
    ErrorResponseAccessDeniedHandler.class,
})
@ActiveProfiles("dev")
@TestPropertySource(properties = "loft.identity.admin-bootstrap.email=Owner@Example.com")
class SecurityChainWebTest {
    @Autowired
    private org.springframework.security.web.FilterChainProxy securityFilterChain;

    @Test
    void customFailureBoundaryWrapsSpringFiltersAndAccountGuardStaysAfterAuthorization() {
        assertThat(securityFilterChain.getFilters("/api/me").stream()
                        .map(Object::getClass)
                        .toList())
                .containsSubsequence(
                        com.jeeklee.loft.shared.support.security.filter.SecurityExceptionHandlerFilter.class,
                        org.springframework.security.web.context.SecurityContextHolderFilter.class,
                        org.springframework.security.web.csrf.CsrfFilter.class,
                        org.springframework.security.web.authentication.logout.LogoutFilter.class,
                        org.springframework.security.web.access.intercept.AuthorizationFilter.class,
                        com.jeeklee.loft.shared.support.security.filter.AccountStateFilter.class);
    }

    @Test
    void encodedAdminUnknownPathMayReturn404BeforeTheAspect() throws Exception {
        var member = devLogin(null, "encoded-member@example.com", "루나");
        mvc.perform(get(java.net.URI.create("/api/%61dmin/unknown-review-route"))
                        .session(member))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("COM-404"));
    }

    @Test
    void encodedAdminInvalidBodyMayReturn400BeforeTheAspect() throws Exception {
        var member = devLogin(null, "encoded-member@example.com", "루나");
        mvc.perform(post(java.net.URI.create("/api/%61dmin/notices"))
                        .session(member)
                        .with(xsrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COM-400"));
    }

    @Test
    void encodedAdminIncompleteMemberIsRejectedByOnboarding() throws Exception {
        var session = devLogin(null, "encoded-incomplete@example.com", null);
        mvc.perform(post(java.net.URI.create("/api/%61dmin/notices"))
                        .session(session)
                        .with(xsrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Notice\",\"body\":\"Hello\",\"pinned\":false}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("IDN-004"));
        org.mockito.Mockito.verifyNoInteractions(noticeAdminService, noticeAdminQueries);
    }

    @Test
    void encodedAdminDemotedSessionPreserves403() throws Exception {
        var session = devLogin(null, "owner@example.com", "루나");
        User stored = users.findByGoogleSubject("dev:owner@example.com").orElseThrow();
        users.save(User.register(
                        stored.id(),
                        new com.jeeklee.loft.identity.domain.model.user.GoogleAccount(
                                "dev:owner@example.com", "owner@example.com", true),
                        IdentityFixtures.NOW)
                .changeNickname(stored.nicknameIfSet().orElseThrow())
                .changeAvatar(stored.avatarIfSet().orElseThrow()));
        assertEncodedAdminForbidden(session);
    }

    @Test
    void encodedAdminDeletedAccountPreserves403() throws Exception {
        var session = devLogin(null, "owner@example.com", "루나");
        users.delete(
                users.findByGoogleSubject("dev:owner@example.com").orElseThrow().id());
        assertEncodedAdminForbidden(session);
        assertThat(session.isInvalid()).isFalse();
    }

    private void assertEncodedAdminForbidden(MockHttpSession session) throws Exception {
        mvc.perform(post(java.net.URI.create("/api/%61dmin/notices"))
                        .session(session)
                        .with(xsrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Notice\",\"body\":\"Hello\",\"pinned\":false}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("COM-403"));
        org.mockito.Mockito.verifyNoInteractions(noticeAdminService, noticeAdminQueries);
    }

    @Test
    void encodedAdminValidMemberRequestNeverInvokesTheHandler() throws Exception {
        assertEncodedAdminForbidden(devLogin(null, "encoded-member@example.com", "루나"));
    }

    @Test
    void generalAuthenticationRuleCoversNormalAndEncodedAdminPaths() throws Exception {
        for (String path : java.util.List.of(
                "/api/admin/notices", "/api/%61dmin/notices", "/api/admin/unknown", "/api/%61dmin/unknown")) {
            mvc.perform(get(java.net.URI.create(path)))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("COM-401"));
        }
    }

    @org.springframework.test.context.bean.override.mockito.MockitoBean
    com.jeeklee.loft.bulletin.application.service.NoticeAdminService noticeAdminService;

    @org.springframework.test.context.bean.override.mockito.MockitoBean
    com.jeeklee.loft.bulletin.application.service.NoticeAdminQueries noticeAdminQueries;

    @Autowired
    MockMvc mvc;

    @Autowired
    InMemoryUserRepository users;

    @BeforeEach
    void reset() {
        users.clear();
    }

    @Test
    void anonymousApiIs401JsonWithAnXsrfCookieAndNoSession() throws Exception {
        MvcResult result = mvc.perform(get("/api/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().doesNotExist("Location"))
                .andExpect(jsonPath("$.code").value("COM-401"))
                .andExpect(cookie().exists("XSRF-TOKEN"))
                .andExpect(cookie().httpOnly("XSRF-TOKEN", false))
                .andReturn();

        assertThat(result.getRequest().getSession(false))
                .as("no session for anonymous 401")
                .isNull();
    }

    @Test
    void anonymousWebSocketHandshakeIs401() throws Exception {
        mvc.perform(get("/ws"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("COM-401"));
    }

    @Test
    void healthIsPublic() throws Exception {
        // No actuator in this slice; ProbeController stands in for the health endpoint.
        mvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(content().string("UP"));
    }

    /** M4: a not-onboarded session can still switch to another dev account (e2e user switching). */
    @Test
    void devLoginWorksWhileLoggedInWithoutNickname() throws Exception {
        MockHttpSession first = devLogin(null, "a@example.com", null);

        devLogin(first, "b@example.com", "루나");

        assertThat(users.findByGoogleSubject("dev:b@example.com")).isPresent();
    }

    @Test
    void googleAuthorizationRedirectsToGoogleWithTheFixedCallbackPath() throws Exception {
        MvcResult result = mvc.perform(get("/oauth2/authorization/google"))
                .andExpect(status().is3xxRedirection())
                .andReturn();

        String location = String.valueOf(result.getResponse().getRedirectedUrl());
        assertThat(location).startsWith("https://accounts.google.com/");
        assertThat(location).contains("scope=openid%20email%20profile");
        assertThat(location).contains("redirect_uri=http://localhost/login/oauth2/code/google");
    }

    @Test
    void googleCallbackErrorRedirectsToLoginWithTheErrorCode() throws Exception {
        MockHttpSession session = (MockHttpSession) mvc.perform(get("/oauth2/authorization/google"))
                .andReturn()
                .getRequest()
                .getSession(false);
        assertThat(session).isNotNull();
        String state = String.valueOf(
                        mvc.perform(get("/oauth2/authorization/google").session(session))
                                .andReturn()
                                .getResponse()
                                .getRedirectedUrl())
                .replaceAll(".*[?&]state=([^&]+).*", "$1");

        mvc.perform(get("/login/oauth2/code/google")
                        .session(session)
                        .param("error", "access_denied")
                        .param("error_description", "<script>alert(1)</script>")
                        .param("state", java.net.URLDecoder.decode(state, java.nio.charset.StandardCharsets.UTF_8)))
                .andExpect(status().is3xxRedirection())
                .andExpect(header().string("Location", "/login?error=access_denied"));
    }

    @Test
    void devLoginWithoutCsrfIs403() throws Exception {
        mvc.perform(post("/api/dev/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"a@example.com\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("COM-403"));
        assertThat(users.findByGoogleSubject("dev:a@example.com")).isEmpty();
    }

    /** R6: the SPA's first POST works with the cookie from any earlier /api response (double submit). */
    @Test
    void devLoginWithTheXsrfCookieFromA401Works() throws Exception {
        Cookie xsrf = mvc.perform(get("/api/me")).andReturn().getResponse().getCookie("XSRF-TOKEN");
        assertThat(xsrf).isNotNull();

        MvcResult login = mvc.perform(post("/api/dev/login")
                        .cookie(xsrf)
                        .header("X-XSRF-TOKEN", xsrf.getValue())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"a@example.com\"}"))
                .andExpect(status().isNoContent())
                .andReturn();

        User user = users.findByGoogleSubject("dev:a@example.com").orElseThrow();
        assertThat(user.email()).isEqualTo("a@example.com");
        MockHttpSession session = (MockHttpSession) login.getRequest().getSession(false);
        assertThat(session).isNotNull();
        mvc.perform(get("/api/me").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value(user.id().value()));
    }

    @Test
    void devLoginChangesTheSessionId() throws Exception {
        MockHttpSession before = (MockHttpSession) mvc.perform(get("/oauth2/authorization/google"))
                .andReturn()
                .getRequest()
                .getSession(false);
        assertThat(before).isNotNull();
        String oldId = before.getId();

        MockHttpSession after = devLogin(before, "a@example.com", null);

        assertThat(after.getId()).isNotEqualTo(oldId);
    }

    @Test
    void userWithoutNicknameIsLimitedToTheAllowList() throws Exception {
        MockHttpSession session = devLogin(null, "a@example.com", null);

        mvc.perform(get("/api/rooms").session(session))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("IDN-004"));
        mvc.perform(get("/ws").session(session))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("IDN-004"));
        mvc.perform(get("/api/me").session(session)).andExpect(status().isOk());
        mvc.perform(put("/api/me/nickname").session(session).with(xsrf())).andExpect(status().isOk());
        mvc.perform(put("/api/me/avatar").session(session).with(xsrf())).andExpect(status().isOk());
        mvc.perform(delete("/api/me").session(session).with(xsrf())).andExpect(status().isOk());
    }

    /** M2 W4: a nickname alone is not onboarded; until the avatar step the same allow-list applies (P10). */
    @Test
    void userWithNicknameButNoAvatarIsLimitedToTheAllowList() throws Exception {
        MockHttpSession session = devLogin(null, "a@example.com", "루나", false);
        assertThat(users.findByGoogleSubject("dev:a@example.com").orElseThrow().nicknameIfSet())
                .isPresent();

        mvc.perform(get("/api/rooms").session(session))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("IDN-004"));
        mvc.perform(get("/ws").session(session))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("IDN-004"));
        mvc.perform(get("/api/me").session(session)).andExpect(status().isOk());
        mvc.perform(put("/api/me/avatar").session(session).with(xsrf())).andExpect(status().isOk());
    }

    @Test
    void devLoginWithNameOnboardsAtOnce() throws Exception {
        MockHttpSession session = devLogin(null, "a@example.com", "루나");

        // The name and the manifest's default avatar: both onboarding steps.
        User user = users.findByGoogleSubject("dev:a@example.com").orElseThrow();
        assertThat(user.onboarded()).isTrue();
        assertThat(user.avatarIfSet()).contains(IdentityFixtures.AVATARS.defaultAppearance());
        mvc.perform(get("/api/rooms").session(session)).andExpect(status().isOk());
    }

    @Test
    void devLoginWithAnInvalidNameIs400() throws Exception {
        mvc.perform(post("/api/dev/login")
                        .with(xsrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"a@example.com\",\"name\":\"!\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("IDN-001"));
    }

    @Test
    void devLoginWithoutEmailIs400() throws Exception {
        mvc.perform(post("/api/dev/login")
                        .with(xsrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COM-400"));
    }

    @Test
    void bootstrapEmailBecomesAdmin() throws Exception {
        devLogin(null, "owner@example.com", null);
        devLogin(null, "someone@example.com", null);

        assertThat(users.findByGoogleSubject("dev:owner@example.com")
                        .orElseThrow()
                        .role())
                .isEqualTo(Role.ADMIN);
        assertThat(users.findByGoogleSubject("dev:someone@example.com")
                        .orElseThrow()
                        .role())
                .isEqualTo(Role.USER);
    }

    @Test
    void unsafeMethodWithoutCsrfIs403EvenWhenLoggedIn() throws Exception {
        MockHttpSession session = devLogin(null, "a@example.com", null);

        mvc.perform(put("/api/me/nickname").session(session))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("COM-403"));
    }

    @Test
    void logoutIs204AndEndsTheSession() throws Exception {
        MockHttpSession session = devLogin(null, "a@example.com", "루나");

        mvc.perform(post("/api/logout").session(session).with(xsrf()))
                .andExpect(status().isNoContent())
                .andExpect(header().doesNotExist("Location"))
                .andExpect(cookie().maxAge("LOFT_SESSION", 0));

        assertThat(session.isInvalid()).isTrue();
        mvc.perform(get("/api/me").session(session)).andExpect(status().isUnauthorized());
    }

    @Test
    void logoutWithoutCsrfIs403AndKeepsTheSession() throws Exception {
        MockHttpSession session = devLogin(null, "a@example.com", "루나");

        mvc.perform(post("/api/logout").session(session)).andExpect(status().isForbidden());

        mvc.perform(get("/api/me").session(session)).andExpect(status().isOk());
    }

    @Test
    void deletedUsersSessionGets401AndIsInvalidated() throws Exception {
        MockHttpSession session = devLogin(null, "a@example.com", "루나");
        users.delete(
                users.findByGoogleSubject("dev:a@example.com").orElseThrow().id());

        mvc.perform(get("/api/me").session(session))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("COM-401"));
        assertThat(session.isInvalid()).isTrue();
    }

    @Test
    void adminAuthorityRunsBeforeTheHandlerAndRechecksStoredRole() throws Exception {
        AdminProbeController.calls = 0;
        mvc.perform(get("/api/admin/probe"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("COM-401"));
        var member = devLogin(null, "member@example.com", "루나");
        mvc.perform(get("/api/admin/probe").session(member))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("COM-403"));
        // Authority checks are performed by the aspect for both admin and ordinary URL prefixes.
        mvc.perform(get("/api/authority-probe").session(member))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("COM-403"));
        var incomplete = devLogin(null, "incomplete@example.com", null);
        mvc.perform(get("/api/admin/probe").session(incomplete))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("IDN-004"));
        assertThat(AdminProbeController.calls).isZero();
        var admin = devLogin(null, "owner@example.com", "루나");
        mvc.perform(get("/api/admin/probe").session(admin)).andExpect(status().isOk());
        assertThat(AdminProbeController.calls).isEqualTo(1);
        User stored = users.findByGoogleSubject("dev:owner@example.com").orElseThrow();
        users.save(User.register(
                        stored.id(),
                        new com.jeeklee.loft.identity.domain.model.user.GoogleAccount(
                                "dev:owner@example.com", "owner@example.com", true),
                        IdentityFixtures.NOW)
                .changeNickname(stored.nicknameIfSet().orElseThrow())
                .changeAvatar(stored.avatarIfSet().orElseThrow()));
        mvc.perform(get("/api/admin/probe").session(admin))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("COM-403"));
        assertThat(AdminProbeController.calls).isEqualTo(1);
    }

    @org.springframework.context.annotation.Configuration(proxyBeanMethods = false)
    @org.springframework.context.annotation.EnableAspectJAutoProxy(proxyTargetClass = true)
    static class AopConfig {}

    @RestController
    @com.jeeklee.loft.shared.support.security.annotation.RequireAuthority(
            com.jeeklee.loft.shared.support.security.enums.Authority.ADMIN)
    static class AdminProbeController {
        static int calls;

        @GetMapping({"/api/admin/probe", "/api/authority-probe"})
        public String probe() {
            calls++;
            return "ok";
        }
    }

    private MockHttpSession devLogin(@Nullable MockHttpSession session, String email, @Nullable String name)
            throws Exception {
        return devLogin(session, email, name, true);
    }

    private MockHttpSession devLogin(
            @Nullable MockHttpSession session, String email, @Nullable String name, boolean avatar) throws Exception {
        String body = name == null
                ? "{\"email\":\"" + email + "\"}"
                : "{\"email\":\"" + email + "\",\"name\":\"" + name + "\",\"avatar\":" + avatar + "}";
        var request = post("/api/dev/login")
                .with(xsrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(body);
        if (session != null) {
            request.session(session);
        }
        MvcResult result =
                mvc.perform(request).andExpect(status().isNoContent()).andReturn();
        MockHttpSession established = (MockHttpSession) result.getRequest().getSession(false);
        assertThat(established).isNotNull();
        return established;
    }

    /**
     * The double-submit pair the SPA sends: {@code XSRF-TOKEN} cookie + the same value in {@code X-XSRF-TOKEN}.
     * Not spring-security-test's {@code csrf()}, which swaps the chain's token repository for the whole MockMvc.
     */
    private static RequestPostProcessor xsrf() {
        return request -> {
            request.setCookies(new Cookie("XSRF-TOKEN", "test-xsrf-token"));
            request.addHeader("X-XSRF-TOKEN", "test-xsrf-token");
            return request;
        };
    }

    /** Stand-ins for U4's /api/me endpoints and some later feature endpoint. */
    @RestController
    static class ProbeController {

        record Who(String name) {}

        @GetMapping("/api/me")
        Who me(@com.jeeklee.loft.shared.support.security.annotation.CurrentUserId String callerId) {
            return new Who(callerId);
        }

        @PutMapping("/api/me/nickname")
        Who rename(@com.jeeklee.loft.shared.support.security.annotation.CurrentUserId String callerId) {
            return new Who(callerId);
        }

        @PutMapping("/api/me/avatar")
        Who avatar(@com.jeeklee.loft.shared.support.security.annotation.CurrentUserId String callerId) {
            return new Who(callerId);
        }

        @DeleteMapping("/api/me")
        Who delete(@com.jeeklee.loft.shared.support.security.annotation.CurrentUserId String callerId) {
            return new Who(callerId);
        }

        @GetMapping("/actuator/health")
        String health() {
            return "UP";
        }

        @GetMapping("/api/rooms")
        String rooms() {
            return "ok";
        }
    }
}
