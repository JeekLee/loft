package com.jeeklee.loft.identity.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jeeklee.loft.api.LoftApplication;
import com.jeeklee.loft.api.error.ErrorResponseWriter;
import com.jeeklee.loft.identity.api.controller.MeController;
import com.jeeklee.loft.identity.api.dev.DevLoginController;
import com.jeeklee.loft.identity.api.security.IdentityLoginConfig;
import com.jeeklee.loft.identity.api.support.IdentityFixtures;
import com.jeeklee.loft.identity.api.support.IdentityTestConfig;
import com.jeeklee.loft.identity.api.support.InMemoryUserRepository;
import com.jeeklee.loft.identity.domain.model.user.AvatarAppearance;
import com.jeeklee.loft.identity.domain.model.user.AvatarAxis;
import com.jeeklee.loft.identity.domain.model.user.GoogleAccount;
import com.jeeklee.loft.identity.domain.model.user.Nickname;
import com.jeeklee.loft.identity.domain.model.user.NicknameName;
import com.jeeklee.loft.identity.domain.model.user.NicknameTag;
import com.jeeklee.loft.identity.domain.model.user.OnboardingStep;
import com.jeeklee.loft.identity.domain.model.user.User;
import com.jeeklee.loft.identity.domain.model.user.UserId;
import com.jeeklee.loft.shared.support.security.handler.ErrorResponseAccessDeniedHandler;
import com.jeeklee.loft.shared.support.security.handler.ErrorResponseAuthenticationEntryPoint;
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
    IdentityLoginConfig.class,
    IdentityTestConfig.class,
    ErrorResponseWriter.class,
    ErrorResponseAuthenticationEntryPoint.class,
    ErrorResponseAccessDeniedHandler.class,
    MeControllerWebTest.RecordingLogoutStep.class,
})
@ActiveProfiles("dev")
@TestPropertySource(properties = "loft.identity.admin-bootstrap.email=owner@example.com")
class MeControllerWebTest {

    private static final AvatarAppearance DEFAULT_LOOK = IdentityFixtures.AVATARS.defaultAppearance();
    private static final AvatarAppearance OTHER_LOOK = IdentityFixtures.OTHER_LOOK;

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
    void malformedStoredPrincipalKeepsThe401Envelope() throws Exception {
        mvc.perform(
                        get("/api/me")
                                .with(org.springframework.security.test.web.servlet.request
                                        .SecurityMockMvcRequestPostProcessors.user("not-a-uuid")))
                .andExpect(status().isUnauthorized())
                .andExpect(content()
                        .json(
                                "{\"code\":\"COM-401\",\"message\":\"Authentication required\",\"timestamp\":\"2026-01-01T00:00:00Z\"}",
                                true));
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
                .andExpect(jsonPath("$.onboarding").value("NICKNAME"))
                // Present and null (not omitted): the web's Viewer has `nickname: ViewerNickname | null`.
                .andExpect(content().string(org.hamcrest.Matchers.containsString("\"nickname\":null")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("\"avatar\":null")));
    }

    @Test
    void getMeAfterTheNicknameStepAsksForTheAvatar() throws Exception {
        MockHttpSession session = devLogin("luna@example.com", "루나", false);

        mvc.perform(get("/api/me").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nickname.name").value("루나"))
                .andExpect(jsonPath("$.onboarding").value("AVATAR"))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("\"avatar\":null")));
    }

    @Test
    void getMeAfterOnboardingHasTheNickname() throws Exception {
        MockHttpSession session = devLogin("luna@example.com", "루나");
        String tag = users.findByGoogleSubject("dev:luna@example.com")
                .orElseThrow()
                .nicknameIfSet()
                .orElseThrow()
                .tag()
                .value();

        mvc.perform(get("/api/me").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nickname.name").value("루나"))
                .andExpect(jsonPath("$.nickname.tag").value(tag))
                .andExpect(jsonPath("$.nickname.display").value("루나#" + tag))
                .andExpect(jsonPath("$.onboarding").value("COMPLETE"))
                .andExpect(jsonPath("$.avatar.skin").value(DEFAULT_LOOK.skin()));
    }

    /** RF5 / ruling R11: an id the current manifest no longer has is shown as the default, never a 500. */
    @Test
    void getMeShowsTheDefaultForAStoredIdTheManifestDropped() throws Exception {
        MockHttpSession session = devLogin("luna@example.com", "루나", false);
        User user = users.findByGoogleSubject("dev:luna@example.com").orElseThrow();
        users.save(user.changeAvatar(OTHER_LOOK.withOption(AvatarAxis.HAIR_STYLE, "mohawk-retired")));

        mvc.perform(get("/api/me").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.avatar.skin").value(OTHER_LOOK.skin()))
                .andExpect(jsonPath("$.avatar.hairStyle").value(DEFAULT_LOOK.hairStyle()))
                .andExpect(jsonPath("$.avatar.hairColor").value(OTHER_LOOK.hairColor()))
                .andExpect(jsonPath("$.onboarding").value("COMPLETE"));
    }

    // --- PUT /api/me/avatar ---

    @Test
    void avatarStepCompletesOnboarding() throws Exception {
        MockHttpSession session = devLogin("luna@example.com", "루나", false);

        mvc.perform(putAvatar(session, avatarJson(OTHER_LOOK)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.avatar.skin").value(OTHER_LOOK.skin()))
                .andExpect(jsonPath("$.avatar.hairStyle").value(OTHER_LOOK.hairStyle()))
                .andExpect(jsonPath("$.avatar.hairColor").value(OTHER_LOOK.hairColor()))
                .andExpect(jsonPath("$.avatar.outfit").value(OTHER_LOOK.outfit()))
                .andExpect(jsonPath("$.avatar.accessory").value(OTHER_LOOK.accessory()))
                .andExpect(jsonPath("$.nickname.name").value("루나"))
                .andExpect(jsonPath("$.onboarding").value("COMPLETE"));
        assertThat(users.findByGoogleSubject("dev:luna@example.com")
                        .orElseThrow()
                        .avatarIfSet())
                .contains(OTHER_LOOK);
    }

    @Test
    void avatarBeforeTheNicknameIsSavedButOnboardingStillAsksForTheNickname() throws Exception {
        MockHttpSession session = devLogin("new@example.com", null);

        mvc.perform(putAvatar(session, avatarJson(OTHER_LOOK)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.avatar.outfit").value(OTHER_LOOK.outfit()))
                .andExpect(jsonPath("$.onboarding").value("NICKNAME"));
    }

    @Test
    void unknownAvatarOptionIs400Idn006() throws Exception {
        MockHttpSession session = devLogin("luna@example.com", "루나", false);

        for (AvatarAxis axis : AvatarAxis.values()) {
            mvc.perform(putAvatar(session, avatarJson(OTHER_LOOK.withOption(axis, "not-in-the-manifest"))))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("IDN-006"));
        }
        assertThat(users.findByGoogleSubject("dev:luna@example.com")
                        .orElseThrow()
                        .avatarIfSet())
                .isEmpty();
    }

    @Test
    void missingAvatarAxisIs400() throws Exception {
        MockHttpSession session = devLogin("luna@example.com", "루나", false);

        mvc.perform(putAvatar(session, "{\"skin\":\"tone-1\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COM-400"));
    }

    @Test
    void putAvatarWithoutXsrfIs403() throws Exception {
        MockHttpSession session = devLogin("luna@example.com", "루나", false);

        mvc.perform(put("/api/me/avatar")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(avatarJson(OTHER_LOOK)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("COM-403"));
    }

    @Test
    void anonymousPutAvatarIs401() throws Exception {
        mvc.perform(put("/api/me/avatar")
                        .with(xsrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(avatarJson(OTHER_LOOK)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("COM-401"));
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
                        .onboardingStep())
                .isEqualTo(OnboardingStep.AVATAR);
    }

    @Test
    void renameKeepsTheTag() throws Exception {
        MockHttpSession session = devLogin("luna@example.com", "루나");
        String tag = users.findByGoogleSubject("dev:luna@example.com")
                .orElseThrow()
                .nicknameIfSet()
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
            users.save(other.changeNickname(new Nickname(luna, NicknameTag.of(tag))));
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

    private MockHttpServletRequestBuilder putAvatar(MockHttpSession session, String json) {
        return put("/api/me/avatar")
                .session(session)
                .with(xsrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(json);
    }

    private static String avatarJson(AvatarAppearance look) {
        return "{\"skin\":\"" + look.skin() + "\",\"hairStyle\":\"" + look.hairStyle() + "\",\"hairColor\":\""
                + look.hairColor() + "\",\"outfit\":\"" + look.outfit() + "\",\"accessory\":\"" + look.accessory()
                + "\"}";
    }

    private MockHttpSession devLogin(String email, @Nullable String name) throws Exception {
        return devLogin(email, name, true);
    }

    /** {@code avatar=false}: the name only, so the avatar step is still open. */
    private MockHttpSession devLogin(String email, @Nullable String name, boolean avatar) throws Exception {
        String body = name == null
                ? "{\"email\":\"" + email + "\"}"
                : "{\"email\":\"" + email + "\",\"name\":\"" + name + "\",\"avatar\":" + avatar + "}";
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
