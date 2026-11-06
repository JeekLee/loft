package com.jeeklee.loft.bulletin.api;

import static org.assertj.core.api.Assertions.*;

import com.fasterxml.jackson.databind.*;
import com.jeeklee.loft.support.IntegrationTest;
import com.jeeklee.loft.support.LoftHttp;
import java.net.http.HttpResponse;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

@IntegrationTest
@ActiveProfiles("e2e")
@TestPropertySource(properties = "loft.identity.admin-bootstrap.email=owner@example.com")
class BulletinApiIT {
    @LocalServerPort
    int port;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    ObjectMapper json;

    LoftHttp http;
    String admin;
    String member;

    @BeforeEach
    void login() {
        http = new LoftHttp(port);
        admin = http.devLogin("owner@example.com", "사장님");
        member = http.devLogin("reader@example.com", "독자");
    }

    @Test
    void authenticationRoleAndCsrf() {
        code(http.get("/api/notices", null), 401, "COM-401");
        code(http.send("POST", "/api/notices/seen", null, null, true), 401, "COM-401");
        code(http.get("/api/admin/notices", null), 401, "COM-401");
        code(http.get("/api/admin/notices", member), 403, "COM-403");
        for (String method : new String[] {"POST", "PUT", "DELETE"}) {
            String path = "/api/admin/notices" + (method.equals("POST") ? "" : "/" + UUID.randomUUID());
            code(http.send(method, path, member, body("제목", "본문", false), true), 403, "COM-403");
            code(http.send(method, path, admin, body("제목", "본문", false), false), 403, "COM-403");
        }
        code(http.send("POST", "/api/notices/seen", member, null, false), 403, "COM-403");
        jdbc.update("update loft.users set role='USER' where google_subject='dev:owner@example.com'");
        code(http.get("/api/admin/notices", admin), 403, "COM-403");
        code(send("POST", "/api/admin/notices", body("제목", "본문", false)), 403, "COM-403");
    }

    @Test
    void validatesDomainAndMissingIds() throws Exception {
        for (String title : new String[] {" ", "가".repeat(61), "😀".repeat(61)})
            code(send("POST", "/api/admin/notices", body(title, "본문", false)), 400, "BLT-001");
        for (String value : new String[] {" ", "한".repeat(2001), "😀".repeat(2001)})
            code(send("POST", "/api/admin/notices", body("제목", value, false)), 400, "BLT-002");
        code(send("POST", "/api/admin/notices", "{}"), 400, "COM-400");
        for (String id : new String[] {UUID.randomUUID().toString(), "not-an-id"}) {
            code(send("PUT", "/api/admin/notices/" + id, body("제목", "본문", false)), 404, "COM-404");
            code(send("DELETE", "/api/admin/notices/" + id, null), 404, "COM-404");
        }
        JsonNode maximum = create("😀".repeat(60), "한😀".repeat(1000), false);
        assertThat(maximum.get("title")
                        .asText()
                        .codePointCount(0, maximum.get("title").asText().length()))
                .isEqualTo(60);
        assertThat(maximum.get("body")
                        .asText()
                        .codePointCount(0, maximum.get("body").asText().length()))
                .isEqualTo(2000);
        JsonNode notice = create("  😀".repeat(1).strip() + " ", " 첫\r\n둘\r셋 ", false);
        assertThat(notice.get("title").asText()).isEqualTo("😀");
        assertThat(notice.get("body").asText()).isEqualTo("첫\n둘\n셋");
        assertThat(UUID.fromString(notice.get("id").asText()).version()).isEqualTo(7);
        String id = notice.get("id").asText();
        JsonNode edited = tree(send("PUT", "/api/admin/notices/" + id, body("수정", "본문", true)), 200);
        assertThat(edited.get("createdAt")).isEqualTo(notice.get("createdAt"));
        assertThat(jdbc.queryForObject("select version from loft.bulletin_notice where id=?", Long.class, id))
                .isEqualTo(1L);

        assertThat(send("DELETE", "/api/admin/notices/" + id, null).statusCode())
                .isEqualTo(204);
        code(send("DELETE", "/api/admin/notices/" + id, null), 404, "COM-404");
    }

    @Test
    void unreadNeverSeenSeenNewNoticeAndEdits() throws Exception {
        assertThat(list().get("unread").asBoolean()).isFalse();
        JsonNode first = create("공지", "본문", false);
        assertThat(list().get("unread").asBoolean()).isTrue();
        seen();
        seen();
        assertThat(list().get("unread").asBoolean()).isFalse();
        tree(send("PUT", "/api/admin/notices/" + first.get("id").asText(), body("수정", "본문", true)), 200);
        assertThat(list().get("unread").asBoolean()).isFalse();
        create("새 공지", "본문", false);
        assertThat(list().get("unread").asBoolean()).isTrue();
        seen();
        assertThat(list().get("unread").asBoolean()).isFalse();
        String secondDevice = http.devLogin("reader@example.com", "독자");
        assertThat(tree(http.get("/api/notices", secondDevice), 200)
                        .get("unread")
                        .asBoolean())
                .isFalse();
    }

    @Test
    void pinnedFirstThenNewestMemberCapAdminAllAndUnreadOutsidePage() throws Exception {
        Instant base = Instant.parse("2026-11-01T00:00:00Z");
        for (int i = 0; i < 55; i++) {
            jdbc.update(
                    "insert into loft.bulletin_notice(id,title,body,pinned,created_at,updated_at,version) values (?,?,?,true,?,?,0)",
                    UUID.randomUUID().toString(),
                    "공지" + i,
                    "본문",
                    java.sql.Timestamp.from(base.plusSeconds(i)),
                    java.sql.Timestamp.from(base.plusSeconds(i)));
        }
        seen();
        create("최신 일반", "본문", false);
        JsonNode result = list();
        assertThat(result.get("notices").size()).isEqualTo(50);
        assertThat(result.get("notices").get(0).get("title").asText()).isEqualTo("공지54");
        assertThat(result.get("notices").get(49).get("title").asText()).isEqualTo("공지5");
        assertThat(result.get("unread").asBoolean()).isTrue();
        JsonNode all = tree(http.get("/api/admin/notices", admin), 200);
        assertThat(all.size()).isEqualTo(56);
        assertThat(all.get(55).get("title").asText()).isEqualTo("최신 일반");
        assertThat(all.get(55).get("author").get("name").asText()).isEqualTo("사장님");
        assertThat(all.get(0).get("author").isNull()).isTrue();
    }

    @Test
    void accountDeletionRemovesReaderAndAnonymizesNotices() throws Exception {
        JsonNode notice = create("남을 공지", "본문", false);
        assertThat(http.send("POST", "/api/notices/seen", admin, null, true).statusCode())
                .isEqualTo(204);
        String author = jdbc.queryForObject(
                "select author_id from loft.bulletin_notice where id=?",
                String.class,
                notice.get("id").asText());
        assertThat(http.send("DELETE", "/api/me", admin, null, true).statusCode())
                .isEqualTo(204);
        assertThat(jdbc.queryForObject(
                        "select count(*) from loft.bulletin_reader where user_id=?", Integer.class, author))
                .isZero();
        assertThat(jdbc.queryForObject(
                        "select author_id from loft.bulletin_notice where id=?",
                        String.class,
                        notice.get("id").asText()))
                .isNull();
        assertThat(list().get("notices").size()).isEqualTo(1);
    }

    @Test
    void rateBudgetsAreEnforcedAndIndependent() {
        for (int i = 0; i < 30; i++) seen();
        code(http.send("POST", "/api/notices/seen", member, null, true), 429, "COM-429");
        assertThat(http.get("/api/notices", member).statusCode()).isEqualTo(200);
        for (int i = 0; i < 30; i++)
            code(send("DELETE", "/api/admin/notices/" + UUID.randomUUID(), null), 404, "COM-404");
        code(send("POST", "/api/admin/notices", body("공지", "본문", false)), 429, "COM-429");
    }

    private JsonNode create(String title, String body, boolean pinned) throws Exception {
        return tree(send("POST", "/api/admin/notices", body(title, body, pinned)), 201);
    }

    private JsonNode list() throws Exception {
        return tree(http.get("/api/notices", member), 200);
    }

    private void seen() {
        assertThat(http.send("POST", "/api/notices/seen", member, null, true).statusCode())
                .isEqualTo(204);
    }

    private HttpResponse<String> send(String method, String path, String body) {
        return http.send(method, path, admin, body, true);
    }

    private JsonNode tree(HttpResponse<String> r, int status) throws Exception {
        assertThat(r.statusCode()).as(r.body()).isEqualTo(status);
        return json.readTree(r.body());
    }

    private String body(String title, String body, boolean pinned) {
        try {
            return json.writeValueAsString(java.util.Map.of("title", title, "body", body, "pinned", pinned));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static void code(HttpResponse<String> r, int status, String code) {
        assertThat(r.statusCode()).as(r.body()).isEqualTo(status);
        assertThat(r.body()).contains("\"code\":\"" + code + "\"");
    }
}
