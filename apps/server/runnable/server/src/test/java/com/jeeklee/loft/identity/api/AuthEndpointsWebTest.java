package com.jeeklee.loft.identity.api;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.jeeklee.loft.api.LoftApplication;
import com.jeeklee.loft.api.config.AuthCutoverConfig;
import com.jeeklee.loft.api.error.ErrorResponseWriter;
import com.jeeklee.loft.identity.api.auth.IdentityLoginConfig;
import com.jeeklee.loft.identity.api.dev.DevLoginController;
import com.jeeklee.loft.identity.api.support.IdentityTestConfig;
import com.jeeklee.loft.shared.support.security.handler.*;
import com.jeeklee.loft.shared.support.security.spi.SecurityChainCustomizer;
import com.jeeklee.loft.support.TestBrowser;
import jakarta.servlet.http.Cookie;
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

@WebMvcTest(controllers = DevLoginController.class)
@ContextConfiguration(classes = LoftApplication.class)
@Import({
    IdentityLoginConfig.class,
    IdentityTestConfig.class,
    ErrorResponseWriter.class,
    ErrorResponseAuthenticationEntryPoint.class,
    ErrorResponseAccessDeniedHandler.class,
    AuthEndpointsWebTest.Origins.class
})
@ActiveProfiles("dev")
class AuthEndpointsWebTest {
    @Autowired
    MockMvc mvc;

    @TestConfiguration(proxyBeanMethods = false)
    static class Origins {
        @Bean
        SecurityChainCustomizer authSameOrigin(
                com.jeeklee.loft.shared.support.security.spi.SecurityErrorWriter writer) {
            return new AuthCutoverConfig().authSameOrigin(writer);
        }
    }

    @Test
    void csrfBootstrapIsAnonymousNoStoreAndSessionless() throws Exception {
        var result = mvc.perform(get("/api/auth/csrf").cookie(new Cookie("LOFT_ACCESS", "invalid")))
                .andExpect(status().isNoContent())
                .andExpect(cookie().exists("XSRF-TOKEN"))
                .andExpect(header().string("Cache-Control", "no-store"))
                .andReturn();
        assertThat(result.getRequest().getSession(false)).isNull();
    }

    @Test
    void refreshIgnoresExpiredAccessRotatesAndLogoutRevokes() throws Exception {
        var browser = login();
        var rotated = mvc.perform(post("/api/auth/refresh")
                        .with(browser)
                        .with(TestBrowser.xsrf())
                        .cookie(new Cookie("LOFT_ACCESS", "invalid")))
                .andExpect(status().isNoContent())
                .andExpect(cookie().exists("LOFT_ACCESS"))
                .andExpect(cookie().exists("LOFT_REFRESH"))
                .andReturn();
        browser.accept(rotated);
        assertThat(rotated.getRequest().getSession(false)).isNull();
        browser.accept(mvc.perform(post("/api/logout").with(browser).with(TestBrowser.xsrf()))
                .andExpect(status().isNoContent())
                .andExpect(cookie().maxAge("LOFT_REFRESH", 0))
                .andExpect(cookie().exists("XSRF-TOKEN"))
                .andReturn());
        mvc.perform(post("/api/auth/refresh").with(browser).with(TestBrowser.xsrf()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("IDN-901"));
    }

    @Test
    void csrfAndSameOriginAreRequiredForRefreshAndLogout() throws Exception {
        var browser = login();
        for (String path : new String[] {"/api/auth/refresh", "/api/logout"}) {
            mvc.perform(post(path).with(browser).header("Origin", "http://localhost"))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("COM-403"));
            mvc.perform(post(path).with(browser).with(TestBrowser.xsrf()).with(request -> {
                        request.removeHeader("Origin");
                        return request;
                    }))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("COM-403"));
            mvc.perform(post(path).with(browser).with(TestBrowser.xsrf()).with(request -> {
                        request.removeHeader("Origin");
                        request.addHeader("Origin", "https://external.example");
                        return request;
                    }))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("COM-403"));
        }
        mvc.perform(post("/api/auth/refresh")
                        .with(browser)
                        .with(TestBrowser.xsrf())
                        .with(request -> {
                            request.removeHeader("Origin");
                            request.addHeader("Referer", "http://localhost/onboarding");
                            return request;
                        }))
                .andExpect(status().isNoContent());
    }

    @Test
    void invalidRefreshLogoutStillClearsBrowserCookiesAndRegeneratesCsrf() throws Exception {
        mvc.perform(post("/api/logout").with(TestBrowser.xsrf()).cookie(new Cookie("LOFT_REFRESH", "invalid")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("IDN-901"))
                .andExpect(cookie().maxAge("LOFT_ACCESS", 0))
                .andExpect(cookie().maxAge("LOFT_REFRESH", 0))
                .andExpect(cookie().maxAge("LOFT_TEMP", 0))
                .andExpect(cookie().exists("XSRF-TOKEN"));
    }

    private TestBrowser login() throws Exception {
        return TestBrowser.from(mvc.perform(post("/api/dev/login")
                        .with(TestBrowser.xsrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"auth-endpoints@example.com\",\"name\":\"루나\",\"avatar\":true}"))
                .andExpect(status().isNoContent())
                .andReturn());
    }
}
