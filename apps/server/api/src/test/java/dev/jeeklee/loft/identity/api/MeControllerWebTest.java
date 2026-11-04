package dev.jeeklee.loft.identity.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import dev.jeeklee.loft.api.LoftApplication;
import dev.jeeklee.loft.api.error.ErrorResponseAccessDeniedHandler;
import dev.jeeklee.loft.api.error.ErrorResponseAuthenticationEntryPoint;
import dev.jeeklee.loft.api.error.ErrorResponseWriter;
import dev.jeeklee.loft.identity.api.dev.DevLoginController;
import dev.jeeklee.loft.identity.api.security.SecurityConfig;
import dev.jeeklee.loft.identity.api.support.IdentityTestConfig;
import dev.jeeklee.loft.identity.api.support.InMemoryUserRepository;
import dev.jeeklee.loft.identity.domain.model.GoogleAccount;
import dev.jeeklee.loft.identity.domain.model.Nickname;
import dev.jeeklee.loft.identity.domain.model.NicknameName;
import dev.jeeklee.loft.identity.domain.model.NicknameTag;
import dev.jeeklee.loft.identity.domain.model.User;
import dev.jeeklee.loft.identity.domain.model.UserId;
import jakarta.servlet.http.Cookie;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.web.authentication.logout.LogoutHandler;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/**
 * Every row of the REST contract (plan "REST 계약") through the real security chain over in-memory use cases.
 * The same rows over real HTTP, PostgreSQL and Spring Session: {@code MeApiIT}.
 */
@WebMvcTest(controllers = {MeController.class, DevLoginController.class})
@ContextConfiguration(classes = LoftApplication.class)
@Import({
    SecurityConfig.class,
    IdentityTestConfig.class,
    ErrorResponseWriter.class,
    ErrorResponseAuthenticationEntryPoint.class,
    ErrorResponseAccessDeniedHandler.class,
    MeControllerWebTest.RecordingLogoutStep.class,
})
@ActiveProfiles("dev")
@TestPropertySource(properties = "loft.identity.admin-bootstrap.email=owner@example.com")
class MeControllerWebTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    InMemoryUserRepository users;

    @Autowired
    RecordingLogoutStep logoutStep;

    @BeforeEach
    void reset() {
        users.clear();
        logoutStep.calls.clear();
    }

    // --- GET /api/me ---

    @Test
    void anonymousGetMeIs401() throws Exception {
        mvc.perform(get("/api/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("COM-401"));
    }

    @Test
    void getMeBeforeOnboardingHasNoNickname() throws Exception {
        MockHttpSession session = devLogin("new@example.com", null);
        User user = users.findByGoogleSubject("dev:new@example.com").orElseThrow();

        mvc.perform(get("/api/me").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(user.id().value()))
                .andExpect(jsonPath("$.email").value("new@example.com"))
                .andExpect(jsonPath("$.role").value("USER"))
                // Present and null (not omitted): the web's Viewer has `nickname: ViewerNickname | null`.
                .andExpect(content().string(org.hamcrest.Matchers.containsString("\"nickname\":null")));
    }

    @Test
    void getMeAfterOnboardingHasTheNickname() throws Exception {
        MockHttpSession session = devLogin("luna@example.com", "루나");
        String tag = users.findByGoogleSubject("dev:luna@example.com")
                .orElseThrow()
                .nickname()
                .orElseThrow()
                .tag()
                .value();

        mvc.perform(get("/api/me").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nickname.name").value("루나"))
                .andExpect(jsonPath("$.nickname.tag").value(tag))
                .andExpect(jsonPath("$.nickname.display").value("루나#" + tag));
    }

    @Test
    void getMeShowsTheAdminRole() throws Exception {
        MockHttpSession session = devLogin("owner@example.com", "지크");

        mvc.perform(get("/api/me").session(session))
                .andExpect(jsonPath("$.role").value("ADMIN"));
    }

    // --- PUT /api/me/nickname ---

    @Test
    void firstNicknameIsNormalizedAndGetsAFourDigitTag() throws Exception {
        MockHttpSession session = devLogin("new@example.com", null);

        mvc.perform(putNickname(session, "  루  나  "))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nickname.name").value("루 나"))
                .andExpect(jsonPath("$.nickname.tag").value(org.hamcrest.Matchers.matchesPattern("[0-9]{4}")))
                .andExpect(jsonPath("$.nickname.display").value(org.hamcrest.Matchers.matchesPattern("루 나#[0-9]{4}")))
                .andExpect(jsonPath("$.email").value("new@example.com"));
        assertThat(users.findByGoogleSubject("dev:new@example.com")
                        .orElseThrow()
                        .onboarded())
                .isTrue();
    }

    @Test
    void renameKeepsTheTag() throws Exception {
        MockHttpSession session = devLogin("luna@example.com", "루나");
        String tag = users.findByGoogleSubject("dev:luna@example.com")
                .orElseThrow()
                .nickname()
                .orElseThrow()
                .tag()
                .value();

        mvc.perform(putNickname(session, "별빛"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nickname.name").value("별빛"))
                .andExpect(jsonPath("$.nickname.tag").value(tag))
                .andExpect(jsonPath("$.nickname.display").value("별빛#" + tag));
    }

    @Test
    void invalidNameIs400Idn001() throws Exception {
        MockHttpSession session = devLogin("new@example.com", null);

        for (String bad : new String[] {"루", "루나!", "열세글자를넘는아주긴이름입니다", "🙂🙂"}) {
            mvc.perform(putNickname(session, bad))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("IDN-001"));
        }
    }

    @Test
    void reservedNameIs400Idn002() throws Exception {
        MockHttpSession session = devLogin("new@example.com", null);

        mvc.perform(putNickname(session, "Admin"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("IDN-002"));
        mvc.perform(putNickname(session, "관 리 자"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("IDN-002"));
    }

    @Test
    void exhaustedTagsIs409Idn003() throws Exception {
        NicknameName luna = NicknameName.of("루나");
        for (int tag = 0; tag <= 9999; tag++) {
            User other = User.register(
                    new UserId(UUID.randomUUID().toString()),
                    new GoogleAccount("other-" + tag, "other" + tag + "@example.com", true),
                    java.time.Instant.EPOCH);
            other.setNickname(new Nickname(luna, NicknameTag.of(tag)));
            users.save(other);
        }
        MockHttpSession session = devLogin("new@example.com", null);

        mvc.perform(putNickname(session, "루나"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("IDN-003"));
    }

    @Test
    void missingNameIs400() throws Exception {
        MockHttpSession session = devLogin("new@example.com", null);

        mvc.perform(put("/api/me/nickname")
                        .session(session)
                        .with(xsrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COM-400"));
    }

    @Test
    void anonymousPutNicknameIs401() throws Exception {
        mvc.perform(putNickname(null, "루나"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("COM-401"));
    }

    // --- DELETE /api/me ---

    @Test
    void deleteMeIs204AndEndsTheSession() throws Exception {
        MockHttpSession session = devLogin("luna@example.com", "루나");

        mvc.perform(delete("/api/me").session(session).with(xsrf()))
                .andExpect(status().isNoContent())
                .andExpect(cookie().maxAge("LOFT_SESSION", 0));

        assertThat(session.isInvalid()).isTrue();
        assertThat(users.findByGoogleSubject("dev:luna@example.com")).isEmpty();
        mvc.perform(get("/api/me").session(session)).andExpect(status().isUnauthorized());
    }

    @Test
    void deleteMeBeforeOnboardingIsAllowed() throws Exception {
        MockHttpSession session = devLogin("new@example.com", null);

        mvc.perform(delete("/api/me").session(session).with(xsrf())).andExpect(status().isNoContent());
    }

    @Test
    void anonymousDeleteMeIs401() throws Exception {
        mvc.perform(delete("/api/me").with(xsrf()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("COM-401"));
    }

    // --- POST /api/logout (U3's filter; listed in the contract) ---

    @Test
    void logoutIs204() throws Exception {
        MockHttpSession session = devLogin("luna@example.com", "루나");

        mvc.perform(post("/api/logout").session(session).with(xsrf())).andExpect(status().isNoContent());
        mvc.perform(get("/api/me").session(session)).andExpect(status().isUnauthorized());
    }

    /** Both ways of ending a session run the same SessionLogout, extra LogoutHandler beans included. */
    @Test
    void deleteMeAndLogoutRunTheSameLogoutSteps() throws Exception {
        MockHttpSession first = devLogin("luna@example.com", "루나");
        String firstId = users.findByGoogleSubject("dev:luna@example.com")
                .orElseThrow()
                .id()
                .value();
        mvc.perform(post("/api/logout").session(first).with(xsrf())).andExpect(status().isNoContent());

        MockHttpSession second = devLogin("star@example.com", "별빛");
        String secondId = users.findByGoogleSubject("dev:star@example.com")
                .orElseThrow()
                .id()
                .value();
        mvc.perform(delete("/api/me").session(second).with(xsrf()))
                .andExpect(status().isNoContent())
                .andExpect(cookie().maxAge("XSRF-TOKEN", 0));

        // Run once per request, while the session and the principal are still there.
        assertThat(logoutStep.calls).containsExactly(firstId, secondId);
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class RecordingLogoutStep {

        final List<String> calls = new CopyOnWriteArrayList<>();

        @Bean
        LogoutHandler recordingLogoutHandler() {
            return (request, response, authentication) -> {
                assertThat(request.getSession(false))
                        .as("session not yet invalidated")
                        .isNotNull();
                calls.add(authentication == null ? "anonymous" : authentication.getName());
            };
        }
    }

    private MockHttpServletRequestBuilder putNickname(@Nullable MockHttpSession session, String name) {
        MockHttpServletRequestBuilder request = put("/api/me/nickname")
                .with(xsrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"" + name + "\"}");
        if (session != null) {
            request.session(session);
        }
        return request;
    }

    private MockHttpSession devLogin(String email, @Nullable String name) throws Exception {
        String body = name == null
                ? "{\"email\":\"" + email + "\"}"
                : "{\"email\":\"" + email + "\",\"name\":\"" + name + "\"}";
        MvcResult result = mvc.perform(post("/api/dev/login")
                        .with(xsrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isNoContent())
                .andReturn();
        MockHttpSession session = (MockHttpSession) result.getRequest().getSession(false);
        assertThat(session).isNotNull();
        return session;
    }

    private static RequestPostProcessor xsrf() {
        return request -> {
            request.setCookies(new Cookie("XSRF-TOKEN", "test-xsrf-token"));
            request.addHeader("X-XSRF-TOKEN", "test-xsrf-token");
            return request;
        };
    }
}
