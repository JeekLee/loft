package com.jeeklee.loft.message;

import static com.jeeklee.loft.message.MessageItSupport.*;
import static org.assertj.core.api.Assertions.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.jeeklee.loft.message.MessageItSupport.Login;
import com.jeeklee.loft.support.*;
import java.net.http.HttpResponse;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

/**
 * Ruling R26 over real HTTP and PostgreSQL: 신고 a received message → a moderation report with the message snapshot,
 * shown in the admin list. Same properties as {@code AdminReportApiIT} so both share one cached context (KI-008).
 */
@IntegrationTest
@ActiveProfiles("e2e")
@TestPropertySource(properties = "loft.identity.admin-bootstrap.email=owner@example.com")
class MessageReportApiIT {
    @LocalServerPort
    int port;

    @Autowired
    JdbcTemplate jdbc;

    LoftHttp http;
    MessageItSupport api;
    private int n;

    @BeforeEach
    void setUp() {
        http = new LoftHttp(port);
        api = new MessageItSupport(http);
    }

    private Login user(String name) {
        return api.login("msg-report-" + UUID.randomUUID() + "@example.com", name + (n++));
    }

    private HttpResponse<String> report(Login who, String messageId, String body) {
        return http.send("POST", "/api/me/messages/" + messageId + "/report", who.cookie(), body, true);
    }

    private HttpResponse<String> report(Login who, String messageId) {
        return report(who, messageId, "{\"reason\":\"SPAM\"}");
    }

    private JsonNode adminReports() {
        Login owner = api.login("owner@example.com", "관리인");
        var response = http.get("/api/admin/reports", owner.cookie());
        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        return json(response).path("items");
    }

    @Test
    void theRecipientReportsAndModerationKeepsTheSnapshot() {
        Login luna = user("루나");
        Login sol = user("솔라");
        JsonNode sent = api.sent(luna, sol.id(), "안녕\n<b>광고</b> 보세요");
        String messageId = sent.path("message").path("id").asText();
        String conversation = sent.path("conversation").path("id").asText();
        String sentAt = sent.path("message").path("createdAt").asText();

        var filed = report(sol, messageId, "{\"reason\":\"SPAM\",\"detail\":\" 계속 광고해요 \"}");

        assertThat(filed.statusCode()).as(filed.body()).isEqualTo(201);
        String reportId = json(filed).path("id").asText();
        Map<String, Object> row = jdbc.queryForMap("select * from loft.reports where id = ?::uuid", reportId);
        assertThat(row.get("reporter_id")).hasToString(sol.id().toString());
        assertThat(row.get("target_id")).hasToString(luna.id().toString());
        assertThat(row.get("reason")).isEqualTo("SPAM");
        assertThat(row.get("detail")).isEqualTo("계속 광고해요");
        assertThat(row.get("subject_kind")).isEqualTo("MESSAGE");
        assertThat(row.get("subject_message_id")).isEqualTo(messageId);
        assertThat(row.get("subject_conversation_id")).isEqualTo(conversation);
        assertThat(row.get("subject_message_body")).isEqualTo("안녕\n<b>광고</b> 보세요");

        JsonNode item = adminReports().get(0);
        assertThat(item.path("id").asText()).isEqualTo(reportId);
        assertThat(item.path("reporterName").asText()).isEqualTo(sol.handle());
        assertThat(item.path("targetName").asText()).isEqualTo(luna.handle());
        assertThat(item.path("reason").asText()).isEqualTo("SPAM");
        JsonNode subject = item.path("subject");
        assertThat(subject.path("kind").asText()).isEqualTo("MESSAGE");
        assertThat(subject.get("studioId").isNull()).isTrue();
        assertThat(subject.path("message").path("messageId").asText()).isEqualTo(messageId);
        assertThat(subject.path("message").path("conversationId").asText()).isEqualTo(conversation);
        assertThat(subject.path("message").path("body").asText()).isEqualTo("안녕\n<b>광고</b> 보세요");
        assertThat(java.time.Instant.parse(
                        subject.path("message").path("sentAt").asText()))
                .isEqualTo(java.time.Instant.parse(sentAt));

        // Reporting files a report only: the message stays, nobody is blocked, nothing is read.
        assertThat(json(api.thread(sol, conversation)).path("items")).hasSize(1);
        assertThat(json(api.conversations(sol)).path("unreadConversations").asInt())
                .isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from loft.blocks", Integer.class))
                .isZero();
        // A member or door-photo report has no message.
        assertThat(http.send(
                                "POST",
                                "/api/reports",
                                sol.cookie(),
                                "{\"targetUserId\":\"" + luna.id() + "\",\"reason\":\"SPAM\"}",
                                true)
                        .statusCode())
                .isEqualTo(201);
        assertThat(adminReports().get(0).path("subject").get("message").isNull())
                .isTrue();
    }

    @Test
    void onlyTheReceivingParticipantMayReportEveryoneElseGetsTheSame404() {
        Login luna = user("루나");
        Login sol = user("솔라");
        Login stranger = user("남");
        String messageId =
                api.sent(luna, sol.id(), "hi").path("message").path("id").asText();

        assertError(report(luna, messageId), 404, "MSG-011");
        assertError(report(stranger, messageId), 404, "MSG-011");
        assertError(report(sol, "0190f5a0-0000-7000-8000-000000000001"), 404, "MSG-011");
        assertError(report(sol, "not-a-uuid"), 400, "MSG-010");
        assertError(report(sol, messageId, "{}"), 400, "MSG-010");
        assertError(report(sol, messageId, "{\"reason\":\"RUDE\"}"), 400, "MSG-010");
        // Every call counts toward the 5-per-10-minutes report budget, so the detail rules go through a second
        // recipient.
        Login star = user("별");
        String other =
                api.sent(luna, star.id(), "hi").path("message").path("id").asText();
        assertError(report(star, other, "{\"reason\":\"OTHER\",\"detail\":\"  \"}"), 400, "MOD-005");
        assertError(
                report(star, other, "{\"reason\":\"SPAM\",\"detail\":\"" + "가".repeat(501) + "\"}"), 400, "MOD-006");
        assertThat(jdbc.queryForObject("select count(*) from loft.reports", Integer.class))
                .isZero();
    }

    @Test
    void duplicatesFollowTheReportRulesOneSharedBudgetNoDedupe() {
        Login luna = user("루나");
        Login sol = user("솔라");
        String messageId =
                api.sent(luna, sol.id(), "hi").path("message").path("id").asText();

        // The same message twice is two reports (reports have no dedupe), and both report endpoints share one budget.
        assertThat(report(sol, messageId).statusCode()).isEqualTo(201);
        assertThat(report(sol, messageId).statusCode()).isEqualTo(201);
        for (int i = 0; i < 3; i++) {
            assertThat(http.send(
                                    "POST",
                                    "/api/reports",
                                    sol.cookie(),
                                    "{\"targetUserId\":\"" + luna.id() + "\",\"reason\":\"SPAM\"}",
                                    true)
                            .statusCode())
                    .isEqualTo(201);
        }
        assertError(report(sol, messageId), 429, "COM-429");
        assertThat(jdbc.queryForObject(
                        "select count(*) from loft.reports where subject_kind = 'MESSAGE'", Integer.class))
                .isEqualTo(2);
    }

    @Test
    void theSnapshotOutlivesTheSendersAccount() {
        Login luna = user("루나");
        Login sol = user("솔라");
        String messageId = api.sent(luna, sol.id(), "지울 수 없는 증거")
                .path("message")
                .path("id")
                .asText();
        assertThat(report(sol, messageId).statusCode()).isEqualTo(201);

        assertThat(http.send("DELETE", "/api/me", luna.cookie(), null, true).statusCode())
                .isEqualTo(204);

        assertThat(jdbc.queryForObject("select count(*) from loft.message", Integer.class))
                .isZero();
        JsonNode item = adminReports().get(0);
        assertThat(item.get("targetName").isNull()).isTrue();
        assertThat(item.path("context").path("targetNickname").asText()).isEqualTo(luna.handle());
        assertThat(item.path("subject").path("message").path("body").asText()).isEqualTo("지울 수 없는 증거");
        // The message is gone, so it cannot be reported again.
        assertError(report(sol, messageId), 404, "MSG-011");
    }
}
