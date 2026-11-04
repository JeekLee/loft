package com.jeeklee.loft.api.config;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jeeklee.loft.shared.ratelimit.RateLimited;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.test.context.support.WithAnonymousUser;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * {@link RateLimited} end to end through MVC (ruling R11): the interceptor refuses with {@code 429 COM-429} and a
 * {@code Retry-After} header through the common error body, the window slides on a virtual clock, budgets are per user
 * and shared by key.
 */
@WebMvcTest(controllers = RateLimitWebTest.LimitedController.class)
@AutoConfigureMockMvc(addFilters = false)
@Import({RateLimitWebTest.LimitedController.class, RateLimitWebTest.VirtualClockConfig.class})
class RateLimitWebTest {

    static final MutableClock CLOCK = new MutableClock(Instant.parse("2026-11-05T10:00:00Z"));

    @Autowired
    MockMvc mvc;

    @BeforeEach
    void freshWindow() {
        // Budgets live as long as the context; an hour later every earlier test's calls have left their window.
        CLOCK.advance(Duration.ofHours(1));
    }

    @Test
    @WithMockUser(username = "alice")
    void overTheLimitIs429WithRetryAfterUntilTheWindowSlides() throws Exception {
        for (int i = 0; i < 3; i++) {
            mvc.perform(get("/api/test/limited")).andExpect(status().isOk());
            CLOCK.advance(Duration.ofSeconds(1));
        }
        mvc.perform(get("/api/test/limited"))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string("Retry-After", "7"))
                .andExpect(jsonPath("$.code").value("COM-429"))
                .andExpect(jsonPath("$.message").value("Too many requests, try again later"))
                .andExpect(jsonPath("$.timestamp").exists());

        CLOCK.advance(Duration.ofMillis(6_500)); // 0.5 s left: still refused, rounded up to 1 s
        mvc.perform(get("/api/test/limited"))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string("Retry-After", "1"));

        CLOCK.advance(Duration.ofMillis(500)); // the first call has left the window
        mvc.perform(get("/api/test/limited")).andExpect(status().isOk());
    }

    @Test
    @WithMockUser(username = "bob")
    void endpointsWithTheSameKeyShareOneBudget() throws Exception {
        mvc.perform(put("/api/test/shared-a")).andExpect(status().isOk());
        mvc.perform(put("/api/test/shared-b")).andExpect(status().isOk());
        mvc.perform(put("/api/test/shared-a")).andExpect(status().isTooManyRequests());
        mvc.perform(put("/api/test/shared-b")).andExpect(status().isTooManyRequests());
    }

    @Test
    @WithMockUser(username = "carol")
    void unannotatedEndpointsAreNotLimited() throws Exception {
        for (int i = 0; i < 20; i++) {
            mvc.perform(get("/api/test/free")).andExpect(status().isOk());
        }
    }

    @Test
    void budgetsArePerUser() throws Exception {
        try {
            for (String user : new String[] {"dave", "erin"}) {
                SecurityContextHolder.getContext()
                        .setAuthentication(UsernamePasswordAuthenticationToken.authenticated(user, null, List.of()));
                for (int i = 0; i < 3; i++) {
                    mvc.perform(get("/api/test/limited")).andExpect(status().isOk());
                }
                mvc.perform(get("/api/test/limited")).andExpect(status().isTooManyRequests());
            }
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    @Test
    @WithMockUser(username = "frank")
    void pathsOutsideTheApiAreNotLimited() throws Exception {
        for (int i = 0; i < 5; i++) {
            mvc.perform(get("/outside/limited")).andExpect(status().isOk());
        }
    }

    @Test
    @WithAnonymousUser
    void callsWithoutAUserAreLeftToTheSecurityChain() throws Exception {
        for (int i = 0; i < 5; i++) {
            mvc.perform(get("/api/test/limited")).andExpect(status().isOk());
        }
    }

    @RestController
    static class LimitedController {

        @GetMapping("/api/test/limited")
        @RateLimited(key = "test-limited", permits = 3, windowSeconds = 10)
        String limited() {
            return "ok";
        }

        @PutMapping("/api/test/shared-a")
        @RateLimited(key = "test-shared", permits = 2, windowSeconds = 60)
        String sharedA() {
            return "ok";
        }

        @PutMapping("/api/test/shared-b")
        @RateLimited(key = "test-shared", permits = 2, windowSeconds = 60)
        String sharedB() {
            return "ok";
        }

        @GetMapping("/outside/limited")
        @RateLimited(key = "test-outside", permits = 1, windowSeconds = 60)
        String outside() {
            return "ok";
        }

        @GetMapping("/api/test/free")
        String free() {
            return "ok";
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class VirtualClockConfig {
        @Bean
        Clock clock() {
            return CLOCK;
        }
    }
}
