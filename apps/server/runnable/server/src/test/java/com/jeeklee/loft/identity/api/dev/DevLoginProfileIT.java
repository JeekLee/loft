package com.jeeklee.loft.identity.api.dev;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jeeklee.loft.identity.api.security.LoftOidcUser;
import com.jeeklee.loft.identity.application.service.GoogleLoginService;
import com.jeeklee.loft.identity.application.service.NicknameService;
import com.jeeklee.loft.identity.domain.model.user.GoogleAccount;
import com.jeeklee.loft.identity.domain.model.user.User;
import com.jeeklee.loft.support.IntegrationTest;
import com.jeeklee.loft.support.LoftHttp;
import jakarta.servlet.http.Cookie;
import java.net.http.HttpResponse;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.ApplicationContext;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Review Focus 1: the production configuration (no profile, as {@code compose.prod.yml} runs it) has no dev
 * login. The bean is absent; anonymous callers cannot even reach the path (401, M5), and a logged-in caller gets
 * a plain 404.
 */
@IntegrationTest
@AutoConfigureMockMvc
class DevLoginProfileIT {

    @LocalServerPort
    int port;

    @Autowired
    ApplicationContext context;

    @Autowired
    MockMvc mvc;

    @Autowired
    GoogleLoginService logins;

    @Autowired
    NicknameService nicknames;

    @Test
    void noDevLoginBeanInProduction() {
        assertThat(context.getBeanNamesForType(DevLoginController.class)).isEmpty();
    }

    @Test
    void anonymousDevLoginIs401InProduction() {
        HttpResponse<String> response =
                new LoftHttp(port).send("POST", "/api/dev/login", null, "{\"email\":\"a@example.com\"}", true);

        assertThat(response.statusCode()).isEqualTo(401);
        assertThat(response.body()).contains("\"code\":\"COM-401\"");
        assertThat(LoftHttp.setCookie(response, LoftHttp.SESSION_COOKIE)).isEmpty();
    }

    @Test
    void loggedInDevLoginIs404InProduction() throws Exception {
        User user = logins.login(new GoogleAccount("sub-prod", "prod@example.com", true), null);
        user = nicknames.set(user.id(), "운영");
        Instant now = Instant.parse("2026-01-01T00:00:00Z");
        OidcIdToken idToken = OidcIdToken.withTokenValue("t")
                .subject("sub-prod")
                .issuedAt(now)
                .expiresAt(now.plusSeconds(60))
                .build();
        LoftOidcUser principal =
                LoftOidcUser.of(com.jeeklee.loft.identity.application.dto.UserData.of(user), idToken, null);

        mvc.perform(post("/api/dev/login")
                        .with(authentication(
                                new OAuth2AuthenticationToken(principal, principal.getAuthorities(), "google")))
                        .cookie(new Cookie("XSRF-TOKEN", LoftHttp.XSRF))
                        .header("X-XSRF-TOKEN", LoftHttp.XSRF)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"a@example.com\"}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("COM-404"));
    }
}
