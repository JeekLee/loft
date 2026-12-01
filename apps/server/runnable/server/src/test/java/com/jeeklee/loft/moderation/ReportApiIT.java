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

    @Autowired
    com.jeeklee.loft.studio.application.service.StudioAllocationService allocation;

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
                http.send("POST", "/api/reports", fresh.session(), body(bob.id(), "SPAM", null), true), 403, "SEC-001");
        assertThat(reportRows()).isZero();
    }

    @Test
    void storesTheReportWithAServerSideContext() throws Exception {
        Login alice = support.login("alice@example.com", "Alice");
        Login bob = support.login("bob@example.com", "Bobby");
        String bobNickname = users.findById(new com.jeeklee.loft.identity.domain.model.user.UserId(bob.id()))
                .orElseThrow()
                .nicknameIfSet()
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

    @Test
    void doorPhotoDerivesOwnerAndVersionAndAdminSeesCurrentVersion() throws Exception {
        Login admin = support.login("owner@example.com", "Boss");
        Login owner = support.login("photo-owner@example.com", "Owner");
        Login reporter = support.login("photo-reporter@example.com", "Reporter");
        String studio = seedStudio(owner, 41);
        String body = photoBody(studio);
        assertCode(http.send("POST", "/api/reports", null, body, true), 401, "COM-401");
        assertCode(http.send("POST", "/api/reports", reporter.session(), body, false), 403, "COM-403");
        assertCode(report(owner, body), 400, "MOD-004");
        HttpResponse<String> response = report(reporter, body);
        assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
        String id = JSON.readTree(response.body()).get("id").asText();
        assertThat(jdbc.queryForMap(
                        "select target_id::text as target, subject_kind, subject_studio_id, subject_photo_version from loft.reports where id = ?::uuid",
                        id))
                .containsEntry("target", owner.id())
                .containsEntry("subject_kind", "DOOR_PHOTO")
                .containsEntry("subject_studio_id", studio)
                .containsEntry("subject_photo_version", 41L);
        jdbc.update("update loft.studio set door_photo_version = 42 where id = ?", studio);
        assertCode(http.get("/api/admin/reports", reporter.session()), 403, "SEC-001");
        JsonNode subject = JSON.readTree(
                        http.get("/api/admin/reports", admin.session()).body())
                .get("items")
                .get(0)
                .get("subject");
        assertThat(subject.get("kind").asText()).isEqualTo("DOOR_PHOTO");
        assertThat(subject.get("studioId").asText()).isEqualTo(studio);
        assertThat(subject.get("studioName").asText()).isEqualTo("사진 작업실");
        assertThat(subject.get("floor").asInt()).isEqualTo(2);
        assertThat(subject.get("slot").asInt()).isEqualTo(1);
        assertThat(subject.get("photoVersion").asLong()).isEqualTo(41);
        assertThat(subject.get("currentPhotoVersion").asLong()).isEqualTo(42);
        jdbc.update("update loft.studio set door_photo_key = null where id = ?", studio);
        assertCode(report(reporter, body), 404, "MOD-008");
        jdbc.update("update loft.studio set status = 'RETURNED', ended_at = now() where id = ?", studio);
        JsonNode archived = JSON.readTree(
                        http.get("/api/admin/reports", admin.session()).body())
                .get("items")
                .get(0)
                .get("subject");
        assertThat(archived.get("studioName").asText()).isEqualTo("사진 작업실");
        assertThat(archived.get("currentPhotoVersion").asLong()).isZero();
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {false, true})
    void realEndClearsCurrentPhotoAndKeepsArchivedMetadata(boolean revoke) throws Exception {
        Login admin = support.login("owner@example.com", "Boss");
        Login owner = support.login("ended-owner@example.com", "Owner");
        Login reporter = support.login("ended-reporter@example.com", "Reporter");
        String studio = seedStudio(owner, 51);
        assertThat(report(reporter, photoBody(studio)).statusCode()).isEqualTo(201);
        if (revoke)
            allocation.revoke(
                    new com.jeeklee.loft.studio.domain.model.studio.StudioId(studio),
                    new com.jeeklee.loft.studio.domain.model.common.MemberId(admin.id()),
                    "회수");
        else allocation.returnStudio(new com.jeeklee.loft.studio.domain.model.common.MemberId(owner.id()));
        JsonNode subject = JSON.readTree(
                        http.get("/api/admin/reports", admin.session()).body())
                .get("items")
                .get(0)
                .get("subject");
        assertThat(subject.get("currentPhotoVersion").asLong()).isZero();
        assertThat(subject.get("studioName").asText()).isEqualTo("사진 작업실");
        assertThat(subject.get("floor").asInt()).isEqualTo(2);
        assertThat(subject.get("slot").asInt()).isEqualTo(1);
        assertThat(jdbc.queryForMap("select door_photo_key, door_photo_version from loft.studio where id=?", studio))
                .containsEntry("door_photo_key", null)
                .containsEntry("door_photo_version", 51L);
        assertThat(jdbc.queryForObject(
                        "select count(*) from loft.storage_object_removals where object_key=?",
                        Integer.class,
                        "door-photos/test.png"))
                .isEqualTo(1);
    }

    @Test
    void missingPublicEndedAndAmbiguousPhotoSubjectsAreRejected() {
        Login reporter = support.login("reporter@example.com", "Reporter");
        Login owner = support.login("studio-owner@example.com", "Owner");
        String studio = seedStudio(owner, 0);
        assertCode(report(reporter, photoBody(studio)), 404, "MOD-008");
        assertCode(report(reporter, photoBody("public-1")), 404, "MOD-008");
        assertCode(report(reporter, photoBody(UUID.randomUUID().toString())), 404, "MOD-008");
        jdbc.update("update loft.studio set status = 'RETURNED', ended_at = now() where id = ?", studio);
        assertCode(report(reporter, photoBody(studio)), 404, "MOD-008");
        assertCode(
                report(
                        reporter,
                        "{\"targetUserId\":\"" + owner.id() + "\",\"subject\":{\"kind\":\"DOOR_PHOTO\",\"studioId\":\""
                                + studio + "\"},\"reason\":\"SPAM\"}"),
                400,
                "MOD-009");
        assertThat(reportRows()).isZero();
    }

    /**
     * Final review serverA m1: a MESSAGE subject is only ever filed by the message BC from the stored message (its
     * snapshot never comes from a client). The public endpoint refuses it, so nobody can forge 쪽지 evidence.
     */
    @Test
    void aMessageSubjectIsRefusedAndStoresNothing() {
        Login reporter = support.login("forged-message@example.com", "Reporter");
        Login target = support.login("forged-target@example.com", "Target");
        String messageId = UUID.randomUUID().toString();
        String conversationId = UUID.randomUUID().toString();
        assertCode(
                report(
                        reporter,
                        "{\"targetUserId\":\"" + target.id()
                                + "\",\"subject\":{\"kind\":\"MESSAGE\",\"studioId\":\"x\","
                                + "\"messageId\":\"" + messageId + "\",\"conversationId\":\"" + conversationId
                                + "\",\"body\":\"꾸며낸 쪽지\"},\"reason\":\"SPAM\"}"),
                400,
                "MOD-009");
        assertCode(
                report(reporter, "{\"subject\":{\"kind\":\"MESSAGE\",\"studioId\":\"x\"},\"reason\":\"SPAM\"}"),
                400,
                "MOD-009");
        assertThat(reportRows()).isZero();
    }

    @Test
    void malformedPhotoSubjectsDoNotStoreReports() {
        Login reporter = support.login("malformed-photo@example.com", "Reporter");
        assertCode(report(reporter, "{\"subject\":{\"kind\":\"DOOR_PHOTO\"},\"reason\":\"SPAM\"}"), 400, "COM-400");
        assertCode(
                report(reporter, "{\"subject\":{\"kind\":\"MEMBER\",\"studioId\":\"room\"},\"reason\":\"SPAM\"}"),
                400,
                "MOD-009");
        assertCode(
                report(reporter, "{\"subject\":{\"kind\":\"DOOR_PHOTO\",\"studioId\":\"\"},\"reason\":\"SPAM\"}"),
                400,
                "MOD-009");
        assertThat(reportRows()).isZero();
    }

    @Test
    void photoAndMemberReportsShareTheFivePerTenMinuteBudget() {
        Login reporter = support.login("budget@example.com", "Reporter");
        Login owner = support.login("budget-owner@example.com", "Owner");
        String studio = seedStudio(owner, 51);
        for (int i = 0; i < 5; i++)
            assertThat(report(reporter, i % 2 == 0 ? photoBody(studio) : body(owner.id(), "SPAM", null))
                            .statusCode())
                    .isEqualTo(201);
        assertRetryAfterWithin(report(reporter, photoBody(studio)), 600);
        assertThat(reportRows()).isEqualTo(5);
    }

    private String seedStudio(Login owner, long version) {
        String studio = UUID.randomUUID().toString();
        jdbc.update(
                "insert into loft.studio (id, kind, floor, slot, name, intro, owner_id, lock_version, status, allocated_at, version, door_photo_key, door_photo_version) values (?, 'ALLOCATED', 2, 1, '사진 작업실', '', ?, 0, 'ALLOCATED', now(), 0, ?, ?)",
                studio,
                owner.id(),
                version == 0 ? null : "door-photos/test.png",
                version);
        return studio;
    }

    private static String photoBody(String studio) {
        return "{\"subject\":{\"kind\":\"DOOR_PHOTO\",\"studioId\":\"" + studio + "\"},\"reason\":\"SPAM\"}";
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
