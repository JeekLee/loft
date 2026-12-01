package com.jeeklee.loft.moderation;

import static com.jeeklee.loft.moderation.ModerationItSupport.assertCode;
import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jeeklee.loft.identity.application.repository.UserRepository;
import com.jeeklee.loft.moderation.ModerationItSupport.Login;
import com.jeeklee.loft.support.IntegrationTest;
import com.jeeklee.loft.support.LoftHttp;
import java.net.http.HttpResponse;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

/**
 * {@code GET /api/admin/reports} (planner contract) over real HTTP and PostgreSQL. {@code owner@example.com} is the
 * bootstrap admin.
 */
@IntegrationTest
@ActiveProfiles("e2e")
@TestPropertySource(properties = "loft.identity.admin-bootstrap.email=owner@example.com")
class AdminReportApiIT {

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
    void anonymousIs401AndNonAdminIs403() {
        assertCode(http.get("/api/admin/reports", null), 401, "COM-401");
        Login alice = support.login("alice@example.com", "Alice");
        assertCode(http.get("/api/admin/reports", alice.session()), 403, "SEC-001");
        Login owner = support.login("owner@example.com", null);
        assertCode(http.get("/api/admin/reports", owner.session()), 403, "SEC-001");
    }

    @Test
    void demotionCountsAtOnceDespiteTheSessionSnapshot() {
        Login owner = support.login("owner@example.com", "Boss");
        assertThat(http.get("/api/admin/reports", owner.session()).statusCode()).isEqualTo(200);

        jdbc.update("update loft.users set role = 'USER' where id = ?", owner.id());

        assertCode(http.get("/api/admin/reports", owner.session()), 403, "COM-403");
    }

    @Test
    void itemsHaveTheContractShapeNewestFirst() throws Exception {
        Login owner = support.login("owner@example.com", "Boss");
        Login alice = support.login("alice@example.com", "Alice");
        Login bob = support.login("bob@example.com", "Bobby");
        file(alice, bob.id(), "OTHER", "설명");
        file(bob, alice.id(), "SPAM", null);
        assertThat(http.send("DELETE", "/api/me", bob.session(), null, true).statusCode())
                .isEqualTo(204);

        HttpResponse<String> response = http.get("/api/admin/reports", owner.session());

        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        JsonNode page = JSON.readTree(response.body());
        assertThat(fieldNames(page)).containsExactlyInAnyOrder("items", "nextCursor");
        assertThat(page.get("nextCursor").isNull()).isTrue();
        JsonNode items = page.get("items");
        assertThat(items).hasSize(2);
        for (JsonNode item : items) {
            assertThat(fieldNames(item))
                    .containsExactlyInAnyOrder(
                            "id",
                            "reporterId",
                            "reporterName",
                            "targetId",
                            "targetName",
                            "reason",
                            "detail",
                            "context",
                            "createdAt",
                            "subject");
        }
        JsonNode newest = items.get(0);
        assertThat(newest.get("reporterId").asText()).isEqualTo(bob.id());
        assertThat(newest.get("reporterName").isNull()).isTrue(); // bob deleted his account
        assertThat(newest.get("targetName").asText()).startsWith("Alice#");
        assertThat(newest.get("reason").asText()).isEqualTo("SPAM");
        assertThat(newest.get("detail").isNull()).isTrue();
        assertThat(newest.get("context").get("targetNickname").asText()).startsWith("Alice#");
        assertThat(newest.get("context").get("floorId").isNull()).isTrue();
        JsonNode older = items.get(1);
        assertThat(older.get("targetName").isNull()).isTrue();
        assertThat(older.get("context").get("targetNickname").asText()).startsWith("Bobby#"); // snapshot survives
        assertThat(older.get("detail").asText()).isEqualTo("설명");
        assertThat(Instant.parse(older.get("createdAt").asText()))
                .isBefore(Instant.parse(newest.get("createdAt").asText()));
    }

    @Test
    void cursorPagesWalkEveryReportOnce() throws Exception {
        Login owner = support.login("owner@example.com", "Boss");
        List<String> seeded = seedReports(7);

        List<String> seen = new ArrayList<>();
        String cursor = null;
        int pages = 0;
        do {
            HttpResponse<String> response = http.get(
                    "/api/admin/reports?limit=3" + (cursor == null ? "" : "&cursor=" + cursor), owner.session());
            assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
            JsonNode page = JSON.readTree(response.body());
            page.get("items").forEach(item -> {
                seen.add(item.get("id").asText());
                assertThat(item.get("subject").get("kind").asText()).isEqualTo("MEMBER");
            });
            cursor = page.get("nextCursor").isNull()
                    ? null
                    : page.get("nextCursor").asText();
            pages++;
        } while (cursor != null);

        assertThat(pages).isEqualTo(3);
        assertThat(seen).isEqualTo(seeded.reversed());
    }

    @Test
    void limitDefaultsTo20AndIsBounded() throws Exception {
        Login owner = support.login("owner@example.com", "Boss");
        seedReports(25);

        JsonNode first =
                JSON.readTree(http.get("/api/admin/reports", owner.session()).body());
        assertThat(first.get("items")).hasSize(20);
        assertThat(first.get("nextCursor").isNull()).isFalse();
        assertThat(JSON.readTree(http.get("/api/admin/reports?limit=100", owner.session())
                                .body())
                        .get("items"))
                .hasSize(25);
        assertCode(http.get("/api/admin/reports?limit=0", owner.session()), 400, "COM-400");
        assertCode(http.get("/api/admin/reports?limit=101", owner.session()), 400, "COM-400");
        assertCode(http.get("/api/admin/reports?limit=x", owner.session()), 400, "COM-400");
        assertCode(http.get("/api/admin/reports?cursor=garbage", owner.session()), 400, "MOD-007");
    }

    private void file(Login who, String target, String reason, @org.jspecify.annotations.Nullable String detail) {
        String body = "{\"targetUserId\":\"" + target + "\",\"reason\":\"" + reason + "\""
                + (detail == null ? "" : ",\"detail\":\"" + detail + "\"") + "}";
        HttpResponse<String> response = http.send("POST", "/api/reports", who.session(), body, true);
        assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
    }

    /** {@code count} reports, oldest first; every two share a timestamp (the id breaks the tie). */
    private List<String> seedReports(int count) {
        List<String> ids = new ArrayList<>();
        Instant base = Instant.parse("2026-11-05T10:00:00Z");
        for (int i = 0; i < count; i++) {
            UUID id = new UUID(0x0190_0000_0000_7000L + i, 0x8000_0000_0000_0000L);
            Timestamp at = Timestamp.from(base.plusSeconds(i / 2));
            jdbc.update(
                    "insert into loft.reports (id, reporter_id, target_id, reason, detail, context, created_at)"
                            + " values (?, ?, ?, 'SPAM', null, cast(? as jsonb), ?)",
                    id,
                    UUID.randomUUID(),
                    UUID.randomUUID(),
                    "{\"capturedAt\":\"" + at.toInstant() + "\"}",
                    at);
            ids.add(id.toString());
        }
        return ids;
    }

    private static List<String> fieldNames(JsonNode node) {
        List<String> names = new ArrayList<>();
        node.fieldNames().forEachRemaining(names::add);
        return names;
    }
}
