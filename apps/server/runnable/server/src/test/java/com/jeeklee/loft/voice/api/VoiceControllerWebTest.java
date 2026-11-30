package com.jeeklee.loft.voice.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jeeklee.loft.api.LoftApplication;
import com.jeeklee.loft.api.error.ErrorResponseWriter;
import com.jeeklee.loft.identity.api.auth.IdentityLoginConfig;
import com.jeeklee.loft.identity.api.dev.DevLoginController;
import com.jeeklee.loft.identity.api.support.IdentityTestConfig;
import com.jeeklee.loft.identity.api.support.InMemoryUserRepository;
import com.jeeklee.loft.shared.support.security.handler.ErrorResponseAccessDeniedHandler;
import com.jeeklee.loft.shared.support.security.handler.ErrorResponseAuthenticationEntryPoint;
import com.jeeklee.loft.support.TestBrowser;
import com.jeeklee.loft.voice.api.controller.VoiceController;
import com.jeeklee.loft.voice.application.dto.VoiceToken;
import com.jeeklee.loft.voice.application.port.VoiceDirectory;
import com.jeeklee.loft.voice.application.service.VoiceService;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/**
 * {@code POST /api/voice/token} through the real security chain (session, CSRF, onboarding gate) over a voice use
 * case with fake ports. Against a real LiveKit:
 * {@code VoiceLiveKitIT}.
 */
@WebMvcTest(controllers = {VoiceController.class, DevLoginController.class})
@ContextConfiguration(classes = LoftApplication.class)
@Import({
    IdentityLoginConfig.class,
    IdentityTestConfig.class,
    ErrorResponseWriter.class,
    ErrorResponseAuthenticationEntryPoint.class,
    ErrorResponseAccessDeniedHandler.class,
    VoiceControllerWebTest.FakeVoice.class,
})
@ActiveProfiles("dev")
class VoiceControllerWebTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    InMemoryUserRepository users;

    @Autowired
    FakeVoice voice;

    @BeforeEach
    void reset() {
        users.clear();
        voice.issued.clear();
    }

    @Test
    void anonymousIs401() throws Exception {
        mvc.perform(post("/api/voice/token").with(xsrf()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("COM-401"));
        assertThat(voice.issued).isEmpty();
    }

    @Test
    void withoutTheCsrfHeaderIs403() throws Exception {
        TestBrowser session = devLogin("luna@example.com", "루나", true);

        mvc.perform(post("/api/voice/token").with(session))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("COM-403"));
        assertThat(voice.issued).isEmpty();
    }

    @Test
    void beforeOnboardingIsRefused() throws Exception {
        TestBrowser session = devLogin("luna@example.com", "루나", false);

        mvc.perform(post("/api/voice/token").with(session).with(xsrf()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("SEC-001"));
        assertThat(voice.issued).isEmpty();
    }

    @Test
    void anOnboardedUserGetsATokenAndTheUrl() throws Exception {
        TestBrowser session = devLogin("luna@example.com", "루나", true);
        String userId = users.findByGoogleSubject("dev:luna@example.com")
                .orElseThrow()
                .id()
                .value();

        mvc.perform(post("/api/voice/token").with(session).with(xsrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").value("token-for-" + userId + "-루나-loft-loft"))
                .andExpect(jsonPath("$.url").value("wss://lk.example.test"))
                .andExpect(jsonPath("$.length()").value(2));
        assertThat(voice.issued).containsExactly(userId);
    }

    private TestBrowser devLogin(String email, String name, boolean avatar) throws Exception {
        String body = "{\"email\":\"" + email + "\",\"name\":\"" + name + "\",\"avatar\":" + avatar + "}";
        MvcResult result = mvc.perform(post("/api/dev/login")
                        .with(xsrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isNoContent())
                .andReturn();
        assertThat(result.getRequest().getSession(false)).isNull();
        TestBrowser session = TestBrowser.from(result);
        assertThat(session).isNotNull();
        return session;
    }

    static RequestPostProcessor xsrf() {
        return TestBrowser.xsrf();
    }

    /** Voice switched on, over fake ports: every user is called 루나. */
    @TestConfiguration(proxyBeanMethods = false)
    static class FakeVoice {

        final List<String> issued = new CopyOnWriteArrayList<>();

        @Bean
        VoiceService voiceService() {
            VoiceDirectory directory = new VoiceDirectory() {
                @Override
                public String worldId() {
                    return "loft";
                }

                @Override
                public Optional<String> displayName(String userId) {
                    return Optional.of("루나");
                }
            };
            return new VoiceService(
                    directory,
                    (room, participant) -> {
                        issued.add(participant.identity());
                        return new VoiceToken(
                                "token-for-" + participant.identity() + "-" + participant.name() + "-" + room.name(),
                                "wss://lk.example.test");
                    },
                    (room, identity) -> {});
        }
    }
}
