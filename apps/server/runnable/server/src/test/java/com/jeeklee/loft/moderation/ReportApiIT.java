package com.jeeklee.loft.moderation;

import static com.jeeklee.loft.moderation.ModerationItSupport.assertCode;
import static com.jeeklee.loft.moderation.ModerationItSupport.assertRetryAfterWithin;
import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jeeklee.loft.identity.application.repository.UserRepository;
import com.jeeklee.loft.moderation.ModerationItSupport.Login;
import com.jeeklee.loft.support.IntegrationTest;
import com.jeeklee.loft.support.LoftHttp;
import java.net.http.HttpResponse;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

/** {@code POST /api/reports} over real HTTP and PostgreSQL (same context as {@code MeApiIT}). */
@IntegrationTest
@ActiveProfiles("e2e")
@TestPropertySource(properties = "loft.identity.admin-bootstrap.email=owner@example.com")
class ReportApiIT {

    private static final ObjectMapper JSON = new ObjectMapper();

    @LocalServerPort
    int port;

    @Autowired
    UserRepository users;

    @Autowired
    JdbcTemplate jdbc;

    LoftHttp http;
    ModerationItSupport support;

    @BeforeEach
    void client() {
        http = new LoftHttp(port);
        support = new ModerationItSupport(http, users);
    }

    @Test
    void anonymousIs401AndCsrfAndOnboardingApply() {
        Login bob = support.login("bob@example.com", "Bobby");
        assertCode(http.send("POST", "/api/reports", null, body(bob.id(), "SPAM", null), true), 401, "COM-401");

        Login alice = support.login("alice@example.com", "Alice");
        assertCode(
                http.send("POST", "/api/reports", alice.session(), body(bob.id(), "SPAM", null), false),
                403,
                "COM-403");
        Login fresh = support.login("fresh@example.com", null);
        assertCode(
                http.send("POST", "/api/reports", fresh.session(), body(bob.id(), "SPAM", null), true), 403, "IDN-004");
        assertThat(reportRows()).isZero();
    }

    @Test
    void storesTheReportWithAServerSideContext() throws Exception {
        Login alice = support.login("alice@example.com", "Alice");
        Login bob = support.login("bob@example.com", "Bobby");
        String bobNickname = users.findById(new com.jeeklee.loft.identity.domain.model.UserId(bob.id()))
                .orElseThrow()
                .nickname()
                .orElseThrow()
                .display();

        HttpResponse<String> response = report(alice, body(bob.id(), "HARASSMENT", "  계속 따라와요 "));

        assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
        String id = JSON.readTree(response.body()).get("id").asText();
        assertThat(UUID.fromString(id).version()).isEqualTo(7);
        Map<String, Object> row = jdbc.queryForMap(
                "select reporter_id::text as reporter, target_id::text as target, reason, detail, context::text as"
                        + " context from loft.reports where id = ?::uuid",
                id);
        assertThat(row)
                .containsEntry("reporter", alice.id())
                .containsEntry("target", bob.id())
                .containsEntry("reason", "HARASSMENT")
                .containsEntry("detail", "계속 따라와요");
        JsonNode context = JSON.readTree((String) row.get("context"));
        assertThat(context.get("targetNickname").asText()).isEqualTo(bobNickname);
        assertThat(Instant.parse(context.get("capturedAt").asText())).isNotNull();
    }

    @Test
    void validationErrors() {
        Login alice = support.login("alice@example.com", "Alice");
        Login bob = support.login("bob@example.com", "Bobby");

        assertCode(report(alice, body(bob.id(), "OTHER", null)), 400, "MOD-005");
        assertCode(report(alice, body(bob.id(), "OTHER", "가".repeat(501))), 400, "MOD-006");
        assertCode(report(alice, body(alice.id(), "SPAM", null)), 400, "MOD-004");
        assertCode(report(alice, body(UUID.randomUUID().toString(), "SPAM", null)), 404, "MOD-002");
        assertThat(reportRows()).isZero();
    }

    @Test
    void malformedBodiesAre400() {
        Login alice = support.login("alice@example.com", "Alice");
        Login bob = support.login("bob@example.com", "Bobby");

        assertCode(report(alice, body(bob.id(), "RUDE", null)), 400, "COM-400");
        assertCode(report(alice, body("nope", "SPAM", null)), 400, "COM-400");
        assertCode(report(alice, "{\"reason\":\"SPAM\"}"), 400, "COM-400");
        assertCode(report(alice, "{\"targetUserId\":\"" + bob.id() + "\"}"), 400, "COM-400");
    }

    @Test
    void fiveReportsPerTenMinutes() {
        Login alice = support.login("alice@example.com", "Alice");
        Login bob = support.login("bob@example.com", "Bobby");

        for (int i = 0; i < 5; i++) {
            assertThat(report(alice, body(bob.id(), "SPAM", null)).statusCode()).isEqualTo(201);
        }
        assertRetryAfterWithin(report(alice, body(bob.id(), "SPAM", null)), 600);
        assertThat(reportRows()).isEqualTo(5);
        assertThat(report(bob, body(alice.id(), "SPAM", null)).statusCode()).isEqualTo(201);
    }

    @Test
    void reportsSurviveTheDeletionOfEitherAccount() {
        Login alice = support.login("alice@example.com", "Alice");
        Login bob = support.login("bob@example.com", "Bobby");
        assertThat(report(alice, body(bob.id(), "SPAM", null)).statusCode()).isEqualTo(201);

        assertThat(http.send("DELETE", "/api/me", bob.session(), null, true).statusCode())
                .isEqualTo(204);
        assertThat(http.send("DELETE", "/api/me", alice.session(), null, true).statusCode())
                .isEqualTo(204);

        assertThat(reportRows()).isEqualTo(1);
    }

    private HttpResponse<String> report(Login who, String json) {
        return http.send("POST", "/api/reports", who.session(), json, true);
    }

    private static String body(String target, String reason, @org.jspecify.annotations.Nullable String detail) {
        return "{\"targetUserId\":\"" + target + "\",\"reason\":\"" + reason + "\""
                + (detail == null ? "" : ",\"detail\":\"" + detail + "\"") + "}";
    }

    private int reportRows() {
        Integer count = jdbc.queryForObject("select count(*) from loft.reports", Integer.class);
        return count == null ? 0 : count;
    }
}
