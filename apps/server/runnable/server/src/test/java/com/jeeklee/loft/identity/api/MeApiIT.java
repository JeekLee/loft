package com.jeeklee.loft.identity.api;

import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.identity.application.repository.UserRepository;
import com.jeeklee.loft.identity.domain.model.user.User;
import com.jeeklee.loft.support.IntegrationTest;
import com.jeeklee.loft.support.LoftHttp;
import java.net.http.HttpResponse;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

/**
 * The REST contract (plan "REST 계약") over real HTTP, PostgreSQL and Spring Session JDBC, logged in through the
 * dev login ({@code e2e} profile). Also Review Focus 2 (deleting the account ends every session of it at once)
 * and 3 (20 parallel renames to the same name get 20 distinct tags).
 */
@IntegrationTest
@ActiveProfiles("e2e")
@TestPropertySource(properties = "loft.identity.admin-bootstrap.email=owner@example.com")
class MeApiIT {

    private static final Pattern TAG = Pattern.compile("\"tag\":\"([0-9]{4})\"");

    @LocalServerPort
    int port;

    @Autowired
    UserRepository users;

    @Autowired
    JdbcTemplate jdbc;

    LoftHttp http;

    @BeforeEach
    void client() {
        http = new LoftHttp(port);
    }

    @Test
    void anonymousCallsAre401() {
        assertCode(http.get("/api/me", null), 401, "COM-401");
        assertCode(http.send("PUT", "/api/me/nickname", null, "{\"name\":\"루나\"}", true), 401, "COM-401");
        assertCode(http.send("DELETE", "/api/me", null, null, true), 401, "COM-401");
    }

    @Test
    void getMeReturnsTheViewer() {
        String session = http.devLogin("owner@example.com", null);
        User user = users.findByGoogleSubject("dev:owner@example.com").orElseThrow();

        HttpResponse<String> response = http.get("/api/me", session);

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.headers().firstValue("Content-Type"))
                .hasValueSatisfying(type -> assertThat(type).startsWith("application/json"));
        assertThat(response.body())
                .isEqualTo("{\"id\":\"" + user.id().value()
                        + "\",\"email\":\"owner@example.com\",\"role\":\"ADMIN\",\"nickname\":null,\"avatar\":null,"
                        + "\"onboarding\":\"NICKNAME\"}");
    }

    @Test
    void putNicknameThenAvatarOnboardsAndRenameKeepsTheTag() {
        String session = http.devLogin("luna@example.com", null);

        HttpResponse<String> first = putNickname(session, "  루나  ");
        assertThat(first.statusCode()).isEqualTo(200);
        String tag = tagOf(first.body());
        assertThat(first.body())
                .contains("\"nickname\":{\"name\":\"루나\",\"tag\":\"" + tag + "\",\"display\":\"루나#" + tag + "\"}");

        HttpResponse<String> renamed = putNickname(session, "별빛");
        assertThat(renamed.statusCode()).isEqualTo(200);
        assertThat(renamed.body()).contains("\"display\":\"별빛#" + tag + "\"");
        assertThat(http.get("/api/me", session).body()).contains("\"display\":\"별빛#" + tag + "\"");
        // The nickname alone is not onboarded (M2 W4): the rest of /api is still closed.
        assertCode(http.get("/api/rooms", session), 403, "SEC-001");

        HttpResponse<String> avatar = http.send(
                "PUT",
                "/api/me/avatar",
                session,
                "{\"skin\":\"tone-1\",\"hairStyle\":\"bob\",\"hairColor\":\"plum\",\"outfit\":\"tee\","
                        + "\"accessory\":\"glasses\"}",
                true);
        assertThat(avatar.statusCode()).as(avatar.body()).isEqualTo(200);
        assertThat(avatar.body())
                .contains("\"avatar\":{\"skin\":\"tone-1\",\"hairStyle\":\"bob\",\"hairColor\":\"plum\","
                        + "\"outfit\":\"tee\",\"accessory\":\"glasses\"}")
                .contains("\"onboarding\":\"COMPLETE\"");
        // Onboarded now: the rest of /api passes the gate (no such endpoint yet → 404, not 403 IDN-004).
        assertThat(http.get("/api/rooms", LoftHttp.authCookies(avatar)).statusCode())
                .isEqualTo(404);
    }

    @Test
    void putNicknameErrors() {
        String session = http.devLogin("luna@example.com", null);

        assertCode(putNickname(session, "루"), 400, "IDN-001");
        assertCode(putNickname(session, "루나!"), 400, "IDN-001");
        assertCode(putNickname(session, "Admin"), 400, "IDN-002");
        assertCode(putNickname(session, "관 리 자"), 400, "IDN-002");
        assertCode(http.send("PUT", "/api/me/nickname", session, "{}", true), 400, "COM-400");
        assertCode(http.send("PUT", "/api/me/nickname", session, "{\"name\":\"루나\"}", false), 403, "COM-403");
    }

    @Test
    void putNicknameWhenEveryTagIsTakenIs409() {
        Timestamp now = Timestamp.from(Instant.parse("2026-01-01T00:00:00Z"));
        List<Object[]> rows = new ArrayList<>();
        for (int tag = 0; tag <= 9999; tag++) {
            rows.add(new Object[] {
                UUID.randomUUID().toString(),
                "seed-" + tag,
                "seed" + tag + "@example.com",
                String.format(java.util.Locale.ROOT, "%04d", tag),
                now
            });
        }
        jdbc.batchUpdate(
                "insert into loft.users (id, google_subject, email, role, nickname_name, nickname_key, nickname_tag,"
                        + " created_at, last_login_at, version) values (?, ?, ?, 'USER', '루나', '루나', ?, ?, ?, 0)",
                rows.stream()
                        .map(r -> new Object[] {r[0], r[1], r[2], r[3], r[4], r[4]})
                        .toList());
        String session = http.devLogin("luna@example.com", null);

        assertCode(putNickname(session, "루나"), 409, "IDN-003");
    }

    @Test
    void deleteMeIs204AndEndsTheSession() {
        String session = http.devLogin("luna@example.com", "루나");

        HttpResponse<String> response = http.send("DELETE", "/api/me", session, null, true);

        assertThat(response.statusCode()).isEqualTo(204);
        assertThat(LoftHttp.setCookie(response, "LOFT_ACCESS"))
                .hasValueSatisfying(cookie -> assertThat(cookie).containsIgnoringCase("Max-Age=0"));
        assertThat(users.findByGoogleSubject("dev:luna@example.com")).isEmpty();
        assertCode(http.send("POST", "/api/auth/refresh", session, null, true), 401, "IDN-901");
    }

    @Test
    void deleteMeWithoutCsrfIs403AndDeletesNothing() {
        String session = http.devLogin("luna@example.com", "루나");

        assertCode(http.send("DELETE", "/api/me", session, null, false), 403, "COM-403");
        assertThat(users.findByGoogleSubject("dev:luna@example.com")).isPresent();
    }

    /** Review Focus 2 / R4: the account's other sessions (other tabs, other browsers) end with the delete. */
    @Test
    void deleteMeEndsEveryOtherSessionOfTheAccount() {
        String tab1 = http.devLogin("luna@example.com", "루나");
        String tab2 = http.devLogin("luna@example.com", null);
        String stranger = http.devLogin("stranger@example.com", "별빛");
        String userId = users.findByGoogleSubject("dev:luna@example.com")
                .orElseThrow()
                .id()
                .value();
        assertThat(sessionsOf(userId)).isZero();

        assertThat(http.send("DELETE", "/api/me", tab1, null, true).statusCode())
                .isEqualTo(204);

        // Gone from the store at once, before the other tab makes any request.
        assertThat(sessionsOf(userId)).isZero();
        assertCode(http.send("POST", "/api/auth/refresh", tab2, null, true), 401, "IDN-901");
        // Other accounts keep their sessions.
        assertThat(http.get("/api/me", stranger).statusCode()).isEqualTo(200);
    }

    @Test
    void logoutIs204() {
        String session = http.devLogin("luna@example.com", "루나");

        assertThat(http.send("POST", "/api/logout", session, null, true).statusCode())
                .isEqualTo(204);
        assertCode(http.send("POST", "/api/auth/refresh", session, null, true), 401, "IDN-901");
    }

    @Test
    void googleAuthorizationRedirectsToGoogle() {
        HttpResponse<String> response = http.get("/oauth2/authorization/google", null);

        assertThat(response.statusCode()).isEqualTo(302);
        assertThat(response.headers().firstValue("Location"))
                .hasValueSatisfying(location -> assertThat(location).startsWith("https://accounts.google.com/"));
    }

    /** Review Focus 3 over HTTP: 20 users set the same name at the same moment → 20 distinct tags, all 200. */
    @Test
    void twentyParallelRenamesToTheSameNameGetDistinctTags() throws Exception {
        int count = 20;
        List<String> sessions = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            sessions.add(http.devLogin("racer" + i + "@example.com", null));
        }
        CountDownLatch start = new CountDownLatch(1);
        List<Future<HttpResponse<String>>> futures = new ArrayList<>();
        try (ExecutorService pool = Executors.newFixedThreadPool(count)) {
            for (String session : sessions) {
                futures.add(pool.submit(() -> {
                    start.await();
                    return putNickname(session, "루나");
                }));
            }
            start.countDown();
            Set<String> tags = new HashSet<>();
            for (Future<HttpResponse<String>> future : futures) {
                HttpResponse<String> response = future.get();
                assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
                tags.add(tagOf(response.body()));
            }
            assertThat(tags).hasSize(count);
        }
        assertThat(jdbc.queryForObject(
                        "select count(distinct nickname_tag) from loft.users where nickname_key = '루나'", Integer.class))
                .isEqualTo(count);
    }

    /** RF5 / ruling R11: a stored id the manifest no longer has reads as the manifest default, never a 500. */
    @Test
    void storedAvatarIdMissingFromTheManifestReadsAsTheDefault() {
        String session = http.devLogin("stale@example.com", "루나");
        jdbc.update("update loft.users set avatar_skin = 'tone-4', avatar_hair_style = 'mohawk-retired',"
                + " avatar_accessory = 'monocle-retired' where google_subject = 'dev:stale@example.com'");

        HttpResponse<String> me = http.get("/api/me", session);

        assertThat(me.statusCode()).as(me.body()).isEqualTo(200);
        // Kept: the valid stored id. Replaced: the dropped ones, by the real manifest's default (short, none).
        assertThat(me.body())
                .contains("\"skin\":\"tone-4\"")
                .contains("\"hairStyle\":\"short\"")
                .contains("\"accessory\":\"none\"")
                .contains("\"onboarding\":\"COMPLETE\"");
    }

    @Test
    void unknownAvatarIdIs400Idn006() {
        String session = http.devLogin("bad@example.com", "루나", false);

        HttpResponse<String> response = http.send(
                "PUT",
                "/api/me/avatar",
                session,
                "{\"skin\":\"tone-9\",\"hairStyle\":\"short\",\"hairColor\":\"brown\",\"outfit\":\"tee\","
                        + "\"accessory\":\"none\"}",
                true);

        assertThat(response.statusCode()).isEqualTo(400);
        assertThat(response.body()).contains("\"code\":\"IDN-006\"");
    }

    private HttpResponse<String> putNickname(String session, String name) {
        return http.send("PUT", "/api/me/nickname", session, "{\"name\":\"" + name + "\"}", true);
    }

    private int sessionsOf(String principalName) {
        Integer count = jdbc.queryForObject(
                "select count(*) from loft.spring_session where principal_name = ?", Integer.class, principalName);
        return count == null ? 0 : count;
    }

    private static String tagOf(String body) {
        Matcher matcher = TAG.matcher(body);
        assertThat(matcher.find()).as(body).isTrue();
        return matcher.group(1);
    }

    private static void assertCode(HttpResponse<String> response, int status, String code) {
        assertThat(response.statusCode()).as(response.body()).isEqualTo(status);
        assertThat(response.body()).contains("\"code\":\"" + code + "\"");
    }
}
