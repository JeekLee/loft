package com.jeeklee.loft.playback.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jeeklee.loft.api.LoftApplication;
import com.jeeklee.loft.api.error.ErrorResponseAccessDeniedHandler;
import com.jeeklee.loft.api.error.ErrorResponseAuthenticationEntryPoint;
import com.jeeklee.loft.api.error.ErrorResponseWriter;
import com.jeeklee.loft.identity.api.dev.DevLoginController;
import com.jeeklee.loft.identity.api.security.SecurityConfig;
import com.jeeklee.loft.identity.api.support.IdentityTestConfig;
import java.util.UUID;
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

/**
 * Playback switched off (ruling R16): no playback controller, so every playback path is unknown (404
 * {@code COM-404}). {@code /api/admin/**} is still guarded first (M4 R27): a non-admin gets 403, an admin 404.
 */
@WebMvcTest(controllers = {PlaybackController.class, AdminHallPlaylistController.class, DevLoginController.class})
@ContextConfiguration(classes = LoftApplication.class)
@Import({
    SecurityConfig.class,
    IdentityTestConfig.class,
    ErrorResponseWriter.class,
    ErrorResponseAuthenticationEntryPoint.class,
    ErrorResponseAccessDeniedHandler.class,
})
@ActiveProfiles("dev")
@TestPropertySource(
        properties = {
            "loft.features.playback=false",
            "loft.identity.admin-bootstrap.email=" + PlaybackControllerWebTest.BOSS
        })
class PlaybackControllerDisabledWebTest {

    @Autowired
    MockMvc mvc;

    @Test
    void everyPlaybackPathIs404ForAnOnboardedUser() throws Exception {
        MockHttpSession luna = login("luna@example.com");
        String item = UUID.randomUUID().toString();

        mvc.perform(get("/api/studios/public-1/playback").session(luna))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("COM-404"));
        mvc.perform(post("/api/studios/public-1/queue")
                        .session(luna)
                        .with(PlaybackControllerWebTest.xsrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"source\":\"SOUNDCLOUD\",\"url\":\"https://soundcloud.com/artist/dQw4w9WgXcQ\"}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("COM-404"));
        mvc.perform(put("/api/studios/public-1/playback/delay")
                        .session(luna)
                        .with(PlaybackControllerWebTest.xsrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"delayMs\":600}"))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/playback/items/" + item + "/media").session(luna))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("COM-404"));
    }

    @Test
    void theHallPlaylistIs403ForANonAdminAnd404ForAnAdmin() throws Exception {
        mvc.perform(get("/api/admin/hall-playlist").session(login("luna@example.com")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("COM-403"));
        mvc.perform(get("/api/admin/hall-playlist").session(login(PlaybackControllerWebTest.BOSS)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("COM-404"));
    }

    @Test
    void anonymousIsStill401() throws Exception {
        mvc.perform(get("/api/studios/public-1/playback"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("COM-401"));
    }

    private MockHttpSession login(String email) throws Exception {
        MvcResult result = mvc.perform(post("/api/dev/login")
                        .with(PlaybackControllerWebTest.xsrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"name\":\"루나\",\"avatar\":true}"))
                .andExpect(status().isNoContent())
                .andReturn();
        MockHttpSession session = (MockHttpSession) result.getRequest().getSession(false);
        assertThat(session).isNotNull();
        return session;
    }
}
