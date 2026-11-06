package com.jeeklee.loft.studio.api;

import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.identity.application.repository.UserRepository;
import com.jeeklee.loft.identity.domain.model.User;
import com.jeeklee.loft.support.IntegrationTest;
import com.jeeklee.loft.support.LoftHttp;
import java.net.http.HttpResponse;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

/**
 * The studio HTTP contract (M4 plan unit S3) over real HTTP, PostgreSQL and sessions, logged in through the dev
 * login ({@code e2e} profile, where {@code loft.features.studios} is on). {@code owner@example.com} is the
 * bootstrap admin. Same context configuration as {@code MeApiIT}, so the context is shared (KI-008).
 *
 * <p>Assumes the migration's seed rows (floor 2, {@code public-1}, {@code public-2}) exist in every test.
 */
@IntegrationTest
@ActiveProfiles("e2e")
@TestPropertySource(properties = "loft.identity.admin-bootstrap.email=owner@example.com")
@ExtendWith(OutputCaptureExtension.class)
class StudioApiIT {

    private static final Pattern ID = Pattern.compile("\"id\":\"([^\"]+)\"");
    private static final Pattern STUDIO_ID = Pattern.compile("\"studioId\":\"([^\"]+)\"");
    private static final Pattern NOTICE_ID = Pattern.compile("\"notices\":\\[\\{\"id\":\"([^\"]+)\"");
    private static final String TIME = "\"[0-9T:.\\-]+Z\"";

    @LocalServerPort
    int port;

    @Autowired
    UserRepository users;

    @Autowired
    JdbcTemplate jdbc;

    LoftHttp http;

    String admin;

    @BeforeEach
    void logIn() {
        http = new LoftHttp(port);
        admin = http.devLogin("owner@example.com", "사장님");
    }

    @Autowired
    com.jeeklee.loft.studio.application.service.StudioBanService bans;

    @Test
    void deletingAnAccountRemovesRegularsAndBansAfterCommit() {
        String owner = http.devLogin("cleanup-owner@example.com", "정리주인");
        String target = http.devLogin("cleanup-target@example.com", "정리손님");
        var targetId = users.findByGoogleSubject("dev:cleanup-target@example.com")
                .orElseThrow()
                .id();
        String appId = group(
                ID,
                post(owner, "/api/studio-applications", application("정리방", "")).body());
        String studioId = group(
                STUDIO_ID,
                post(admin, "/api/admin/studio-applications/" + appId + "/approve", null)
                        .body());
        assertThat(post(owner, "/api/me/studio/regulars", "{\"userId\":\"" + targetId.value() + "\"}")
                        .statusCode())
                .isEqualTo(200);
        bans.ban(
                new com.jeeklee.loft.studio.domain.model.StudioId(studioId),
                new com.jeeklee.loft.studio.domain.model.MemberId(targetId.value()),
                10);
        assertThat(http.send("DELETE", "/api/me", target, null, true).statusCode())
                .isEqualTo(204);
        assertThat(jdbc.queryForObject(
                        "select count(*) from loft.studio_regular where member_id=?::uuid",
                        Integer.class,
                        targetId.value()))
                .isZero();
        assertThat(jdbc.queryForObject(
                        "select count(*) from loft.studio_ban where member_id=?::uuid",
                        Integer.class,
                        targetId.value()))
                .isZero();
    }

    @Test
    void regularsAreOwnerOnlyCsrfProtectedExactAndIdempotent() {
        String owner = http.devLogin("regular-owner@example.com", "단골주인");
        String target = http.devLogin("regular-target@example.com", "가나다");
        String targetId = users.findByGoogleSubject("dev:regular-target@example.com")
                .orElseThrow()
                .id()
                .value();
        var nickname = users.findByGoogleSubject("dev:regular-target@example.com")
                .orElseThrow()
                .nickname()
                .orElseThrow();
        String appId = group(
                ID,
                post(owner, "/api/studio-applications", application("단골방", "")).body());
        String studioId = group(
                STUDIO_ID,
                post(admin, "/api/admin/studio-applications/" + appId + "/approve", null)
                        .body());
        assertCode(http.get("/api/me/studio/regulars", null), 401, "COM-401");
        assertCode(http.get("/api/me/studio/regulars", target), 409, "STU-013");
        assertCode(
                http.send("POST", "/api/me/studio/regulars", owner, "{\"userId\":\"" + targetId + "\"}", false),
                403,
                "COM-403");
        assertCode(post(owner, "/api/me/studio/regulars", "{}"), 400, "STU-023");
        assertCode(
                post(owner, "/api/me/studio/regulars", "{\"nickname\":\"가나다#0000\",\"userId\":\"" + targetId + "\"}"),
                400,
                "STU-023");
        assertCode(
                post(
                        owner,
                        "/api/me/studio/regulars",
                        "{\"nickname\":\"가나#" + nickname.tag().value() + "\"}"),
                404,
                "STU-022");
        String nfd = java.text.Normalizer.normalize(nickname.name().value(), java.text.Normalizer.Form.NFD);
        var added = post(
                owner,
                "/api/me/studio/regulars",
                "{\"nickname\":\"" + nfd + "#" + nickname.tag().value() + "\"}");
        assertThat(added.statusCode()).isEqualTo(200);
        assertThat(added.body()).contains("\"userId\":\"" + targetId + "\"", "\"max\":50");
        assertThat(post(owner, "/api/me/studio/regulars", "{\"userId\":\"" + targetId + "\"}")
                        .body())
                .isEqualTo(added.body());
        assertThat(http.get("/api/studios/" + studioId, target).body()).contains("\"viewerIsRegular\":true");
        String ownerId = users.findByGoogleSubject("dev:regular-owner@example.com")
                .orElseThrow()
                .id()
                .value();
        assertCode(post(owner, "/api/me/studio/regulars", "{\"userId\":\"" + ownerId + "\"}"), 400, "STU-021");
        assertThat(http.send("DELETE", "/api/me/studio/regulars/" + targetId, owner, null, true)
                        .statusCode())
                .isEqualTo(204);
        assertThat(http.get("/api/me/studio/regulars", owner).body()).contains("\"regulars\":[]");
    }

    @Test
    void concurrentRegularAddsCannotExceedFifty() throws Exception {
        String owner = http.devLogin("cap-owner@example.com", "상한주인");
        http.devLogin("cap-a@example.com", "상한가");
        http.devLogin("cap-b@example.com", "상한나");
        String first = users.findByGoogleSubject("dev:cap-a@example.com")
                .orElseThrow()
                .id()
                .value();
        String second = users.findByGoogleSubject("dev:cap-b@example.com")
                .orElseThrow()
                .id()
                .value();
        String appId = group(
                ID,
                post(owner, "/api/studio-applications", application("상한방", "")).body());
        String studioId = group(
                STUDIO_ID,
                post(admin, "/api/admin/studio-applications/" + appId + "/approve", null)
                        .body());
        for (int n = 0; n < 49; n++) {
            String email = "cap-existing-" + n + "@example.com";
            http.devLogin(email, "기존단골" + n);
            String member =
                    users.findByGoogleSubject("dev:" + email).orElseThrow().id().value();
            jdbc.update(
                    "insert into loft.studio_regular(studio_id,member_id,added_at) values (?,?::uuid,now())",
                    studioId,
                    member);
        }
        var a = java.util.concurrent.CompletableFuture.supplyAsync(
                () -> post(owner, "/api/me/studio/regulars", "{\"userId\":\"" + first + "\"}"));
        var b = java.util.concurrent.CompletableFuture.supplyAsync(
                () -> post(owner, "/api/me/studio/regulars", "{\"userId\":\"" + second + "\"}"));
        assertThat(java.util.List.of(a.get().statusCode(), b.get().statusCode()))
                .containsExactlyInAnyOrder(200, 409);
        assertThat(jdbc.queryForObject(
                        "select count(*) from loft.studio_regular where studio_id=?", Integer.class, studioId))
                .isEqualTo(50);
        var failed = a.get().statusCode() == 409 ? a.get() : b.get();
        assertThat(failed.body()).contains("STU-020");
    }

    @Test
    void anonymousCallsAre401() {
        assertCode(http.get("/api/me/studio", null), 401, "COM-401");
        assertCode(http.send("POST", "/api/studio-applications", null, application("a", ""), true), 401, "COM-401");
        assertCode(http.get("/api/admin/studios", null), 401, "COM-401");
        assertCode(
                http.send("POST", "/api/admin/studios/public-1/revoke", null, "{\"reason\":\"x\"}", true),
                401,
                "COM-401");
    }

    @Test
    void membersReadStudioInfoWithoutPrivateFields() {
        String luna = http.devLogin("luna@example.com", "루나");
        String applicationId = group(
                ID,
                post(luna, "/api/studio-applications", application("방", "private intro"))
                        .body());
        String studioId = group(
                STUDIO_ID,
                post(admin, "/api/admin/studio-applications/" + applicationId + "/approve", null)
                        .body());
        String tag = users.findByGoogleSubject("dev:luna@example.com")
                .orElseThrow()
                .nickname()
                .orElseThrow()
                .tag()
                .value();
        put(luna, "/api/me/studio/lock", "{\"password\":\"open-sesame\"}");

        HttpResponse<String> response = http.get("/api/studios/" + studioId, admin);
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body())
                .isEqualTo(
                        "{\"id\":\"" + studioId
                                + "\",\"kind\":\"ALLOCATED\",\"name\":\"방\",\"owner\":{\"name\":\"루나\",\"tag\":\""
                                + tag
                                + "\"},\"floorNumber\":2,\"slot\":1,\"locked\":true,\"viewerIsRegular\":false,\"plateColor\":null,\"doorIntro\":\"\",\"doorPhotoVersion\":0}");
        for (int n = 1; n <= 2; n++) {
            HttpResponse<String> publicRoom = http.get("/api/studios/public-" + n, luna);
            assertThat(publicRoom.statusCode()).isEqualTo(200);
            assertThat(publicRoom.body())
                    .isEqualTo(
                            "{\"id\":\"public-" + n + "\",\"kind\":\"PUBLIC\",\"name\":\"공개 작업실 " + n
                                    + "\",\"owner\":null,\"floorNumber\":1,\"slot\":" + n
                                    + ",\"locked\":false,\"viewerIsRegular\":false,\"plateColor\":null,\"doorIntro\":\"\",\"doorPhotoVersion\":0}");
        }
        assertCode(http.get("/api/studios/no-such-studio", luna), 404, "COM-404");
        assertCode(http.get("/api/studios/public-1", null), 401, "COM-401");
        post(luna, "/api/me/studio/return", null);
        assertCode(http.get("/api/studios/" + studioId, admin), 404, "COM-404");
    }

    @Test
    void studioInfoRequiresCompletedOnboarding() {
        String incomplete = http.devLogin("new@example.com", "새 회원", false);
        assertCode(http.get("/api/studios/public-1", incomplete), 403, "IDN-004");
    }

    @Test
    void studioInfoReadBudgetIsSixtyPerMinutePerMember() {
        String luna = http.devLogin("luna@example.com", "루나");
        for (int i = 0; i < 60; i++) {
            assertThat(http.get("/api/studios/public-1", luna).statusCode()).isEqualTo(200);
        }
        HttpResponse<String> limited = http.get("/api/studios/public-2", luna);
        assertCode(limited, 429, "COM-429");
        assertThat(limited.headers().firstValue("Retry-After")).isPresent();
        assertThat(http.get("/api/studios/public-1", admin).statusCode()).isEqualTo(200);
    }

    @Test
    void aNewUserHasNoStudioNoApplicationAndNoNotices() {
        String luna = http.devLogin("luna@example.com", "루나");

        HttpResponse<String> response = http.get("/api/me/studio", luna);

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body()).isEqualTo("{\"studio\":null,\"application\":null,\"notices\":[]}");
    }

    @Test
    void applyApproveAckRenameLockAndRevoke() {
        String luna = http.devLogin("luna@example.com", "루나");
        User lunaUser = users.findByGoogleSubject("dev:luna@example.com").orElseThrow();
        String tag = lunaUser.nickname().orElseThrow().tag().value();

        // apply
        HttpResponse<String> applied = post(luna, "/api/studio-applications", application("  루나의 방 ", "안녕\n하세요"));
        assertThat(applied.statusCode()).isEqualTo(201);
        String applicationId = group(ID, applied.body());
        assertThat(applied.body()).isEqualTo("{\"id\":\"" + applicationId + "\"}");
        assertThat(http.get("/api/me/studio", luna).body())
                .matches("\\{\"studio\":null,\"application\":\\{\"id\":\"" + applicationId
                        + "\",\"name\":\"루나의 방\",\"intro\":\"안녕\\\\n하세요\",\"status\":\"PENDING\",\"submittedAt\":"
                        + TIME + "},\"notices\":\\[]}");
        assertCode(post(luna, "/api/studio-applications", application("두번째", "")), 409, "STU-008");

        // the admin's queue
        HttpResponse<String> queue = http.get("/api/admin/studio-applications", admin);
        assertThat(queue.statusCode()).isEqualTo(200);
        assertThat(queue.body())
                .matches("\\[\\{\"id\":\"" + applicationId + "\",\"applicant\":\\{\"userId\":\""
                        + lunaUser.id().value() + "\",\"name\":\"루나\",\"tag\":\"" + tag
                        + "\"},\"name\":\"루나의 방\",\"intro\":\"안녕\\\\n하세요\",\"submittedAt\":" + TIME
                        + "}]");

        // approve
        HttpResponse<String> approved =
                post(admin, "/api/admin/studio-applications/" + applicationId + "/approve", null);
        assertThat(approved.statusCode()).isEqualTo(200);
        String studioId = group(STUDIO_ID, approved.body());
        assertThat(approved.body()).isEqualTo("{\"studioId\":\"" + studioId + "\",\"floor\":2,\"slot\":1}");
        assertCode(post(admin, "/api/admin/studio-applications/" + applicationId + "/approve", null), 409, "STU-013");
        assertThat(http.get("/api/admin/studio-applications", admin).body()).isEqualTo("[]");

        // the applicant sees the studio and the APPROVED notice
        String mine = http.get("/api/me/studio", luna).body();
        String noticeId = group(NOTICE_ID, mine);
        assertThat(mine)
                .matches("\\{\"studio\":\\{\"id\":\"" + studioId
                        + "\",\"name\":\"루나의 방\",\"intro\":\"안녕\\\\n하세요\",\"floor\":2,\"slot\":1,\"locked\":false,\"plateColor\":null,\"doorIntro\":\"\",\"doorPhotoVersion\":0},"
                        + "\"application\":null,\"notices\":\\[\\{\"id\":\"" + noticeId
                        + "\",\"kind\":\"APPROVED\",\"studioName\":\"루나의 방\",\"reason\":null,\"floor\":2,\"slot\":1,"
                        + "\"createdAt\":" + TIME + "}]}");

        // ack hides the notice; acking again is fine; someone else's notice or an unknown id is 404
        assertCode(post(admin, "/api/me/studio/notices/" + noticeId + "/ack", null), 404, "COM-404");
        assertThat(post(luna, "/api/me/studio/notices/" + noticeId + "/ack", null)
                        .statusCode())
                .isEqualTo(204);
        assertThat(post(luna, "/api/me/studio/notices/" + noticeId + "/ack", null)
                        .statusCode())
                .isEqualTo(204);
        assertThat(http.get("/api/me/studio", luna).body()).endsWith("\"notices\":[]}");
        assertCode(post(luna, "/api/me/studio/notices/not-a-uuid/ack", null), 404, "COM-404");

        // the admin's studio list: the public ones and the allocated one
        HttpResponse<String> studios = http.get("/api/admin/studios", admin);
        assertThat(studios.statusCode()).isEqualTo(200);
        assertThat(studios.body())
                .matches("\\[\\{\"id\":\"public-1\",\"kind\":\"PUBLIC\",\"floor\":1,\"slot\":1,\"name\":\"공개 작업실 1\","
                        + "\"owner\":null,\"locked\":false,\"allocatedAt\":null,\"doorPhotoVersion\":0},"
                        + "\\{\"id\":\"public-2\",\"kind\":\"PUBLIC\",\"floor\":1,\"slot\":2,\"name\":\"공개 작업실 2\","
                        + "\"owner\":null,\"locked\":false,\"allocatedAt\":null,\"doorPhotoVersion\":0},"
                        + "\\{\"id\":\"" + studioId + "\",\"kind\":\"ALLOCATED\",\"floor\":2,\"slot\":1,"
                        + "\"name\":\"루나의 방\",\"owner\":\\{\"userId\":\""
                        + lunaUser.id().value()
                        + "\",\"name\":\"루나\",\"tag\":\"" + tag + "\"},\"locked\":false,\"allocatedAt\":" + TIME
                        + ",\"doorPhotoVersion\":0}]");

        // rename
        HttpResponse<String> renamed = put(luna, "/api/me/studio/name", "{\"name\":\" 새 이름 \"}");
        assertThat(renamed.statusCode()).isEqualTo(200);
        assertThat(renamed.body())
                .isEqualTo(
                        "{\"id\":\"" + studioId
                                + "\",\"name\":\"새 이름\",\"intro\":\"안녕\\n하세요\",\"floor\":2,\"slot\":1,\"locked\":false,\"plateColor\":null,\"doorIntro\":\"\",\"doorPhotoVersion\":0}");
        assertCode(put(luna, "/api/me/studio/name", "{\"name\":\"" + "가".repeat(21) + "\"}"), 400, "STU-009");

        // lock, change, unlock
        assertThat(put(luna, "/api/me/studio/lock", "{\"password\":\"open-sesame\"}")
                        .statusCode())
                .isEqualTo(204);
        assertThat(http.get("/api/me/studio", luna).body()).contains("\"locked\":true");
        assertThat(http.get("/api/admin/studios", admin).body()).contains("\"locked\":true");
        assertCode(put(luna, "/api/me/studio/lock", "{\"password\":\"abc\"}"), 400, "STU-011");
        assertThat(send(luna, "DELETE", "/api/me/studio/lock", null).statusCode())
                .isEqualTo(204);
        assertThat(http.get("/api/me/studio", luna).body()).contains("\"locked\":false");

        // revoke
        assertCode(post(admin, "/api/admin/studios/" + studioId + "/revoke", "{\"reason\":\"   \"}"), 400, "STU-014");
        assertThat(post(admin, "/api/admin/studios/" + studioId + "/revoke", "{\"reason\":\"규칙 위반\"}")
                        .statusCode())
                .isEqualTo(204);
        assertCode(http.get("/api/studios/" + studioId, luna), 404, "COM-404");
        assertCode(post(admin, "/api/admin/studios/" + studioId + "/revoke", "{\"reason\":\"다시\"}"), 409, "STU-013");
        assertCode(post(admin, "/api/admin/studios/public-1/revoke", "{\"reason\":\"공개\"}"), 409, "STU-013");
        assertCode(post(admin, "/api/admin/studios/no-such-studio/revoke", "{\"reason\":\"x\"}"), 404, "COM-404");
        assertThat(http.get("/api/me/studio", luna).body())
                .matches("\\{\"studio\":null,\"application\":null,\"notices\":\\[\\{\"id\":\"[^\"]+\","
                        + "\"kind\":\"REVOKED\",\"studioName\":\"새 이름\",\"reason\":\"규칙 위반\",\"floor\":2,\"slot\":1,"
                        + "\"createdAt\":" + TIME + "}]}");
    }

    @Test
    void rejectStoresTheReasonForTheApplicant() {
        String luna = http.devLogin("luna@example.com", "루나");
        String applicationId = group(
                ID, post(luna, "/api/studio-applications", application("방", "")).body());

        assertCode(
                post(admin, "/api/admin/studio-applications/" + applicationId + "/reject", "{\"reason\":\"\"}"),
                400,
                "STU-014");
        assertThat(post(
                                admin,
                                "/api/admin/studio-applications/" + applicationId + "/reject",
                                "{\"reason\":\"이름이 길어요\"}")
                        .statusCode())
                .isEqualTo(204);
        assertCode(
                post(admin, "/api/admin/studio-applications/" + applicationId + "/reject", "{\"reason\":\"다시\"}"),
                409,
                "STU-013");
        assertThat(http.get("/api/me/studio", luna).body())
                .matches("\\{\"studio\":null,\"application\":null,\"notices\":\\[\\{\"id\":\"[^\"]+\","
                        + "\"kind\":\"REJECTED\",\"studioName\":\"방\",\"reason\":\"이름이 길어요\",\"floor\":null,"
                        + "\"slot\":null,\"createdAt\":" + TIME + "}]}");

        String unknown = "0190a000-0000-7000-8000-000000000000";
        assertCode(post(admin, "/api/admin/studio-applications/" + unknown + "/approve", null), 404, "COM-404");
        assertCode(
                post(admin, "/api/admin/studio-applications/" + unknown + "/reject", "{\"reason\":\"x\"}"),
                404,
                "COM-404");
        assertCode(post(admin, "/api/admin/studio-applications/not-a-uuid/approve", null), 404, "COM-404");
    }

    @Test
    void theOwnerReturnsTheStudio() {
        String luna = http.devLogin("luna@example.com", "루나");
        String applicationId = group(
                ID, post(luna, "/api/studio-applications", application("방", "")).body());
        post(admin, "/api/admin/studio-applications/" + applicationId + "/approve", null);

        assertThat(post(luna, "/api/me/studio/return", null).statusCode()).isEqualTo(204);

        assertThat(http.get("/api/me/studio", luna).body()).startsWith("{\"studio\":null,\"application\":null,");
        assertCode(post(luna, "/api/me/studio/return", null), 403, "STU-012");
    }

    @Test
    void ownerCallsWithoutAStudioAre403Stu012() {
        String luna = http.devLogin("luna@example.com", "루나");

        assertCode(put(luna, "/api/me/studio/name", "{\"name\":\"방\"}"), 403, "STU-012");
        assertCode(put(luna, "/api/me/studio/lock", "{\"password\":\"open-sesame\"}"), 403, "STU-012");
        assertCode(send(luna, "DELETE", "/api/me/studio/lock", null), 403, "STU-012");
        assertCode(post(luna, "/api/me/studio/return", null), 403, "STU-012");
    }

    @Test
    void applicationsAreValidated() {
        String luna = http.devLogin("luna@example.com", "루나");

        assertCode(post(luna, "/api/studio-applications", application("  ", "")), 400, "STU-009");
        assertCode(post(luna, "/api/studio-applications", application("한\n줄", "")), 400, "STU-009");
        assertCode(post(luna, "/api/studio-applications", application("방", "가".repeat(201))), 400, "STU-010");
        assertCode(post(luna, "/api/studio-applications", "{\"intro\":\"\"}"), 400, "COM-400");
        assertCode(post(luna, "/api/studio-applications", "{\"name\":\"방\"}"), 400, "COM-400");
        assertCode(put(luna, "/api/me/studio/lock", "{}"), 400, "COM-400");
        assertCode(post(admin, "/api/admin/studios/public-1/revoke", "{}"), 400, "COM-400");
    }

    @Test
    void unsafeCallsNeedTheCsrfHeader() {
        String luna = http.devLogin("luna@example.com", "루나");

        assertCode(http.send("POST", "/api/studio-applications", luna, application("방", ""), false), 403, "COM-403");
        assertCode(
                http.send("POST", "/api/admin/studios/public-1/revoke", admin, "{\"reason\":\"x\"}", false),
                403,
                "COM-403");
    }

    @Test
    void adminCallsNeedTheAdminRole() {
        String luna = http.devLogin("luna@example.com", "루나");
        String applicationId = group(
                ID, post(luna, "/api/studio-applications", application("방", "")).body());

        assertCode(http.get("/api/admin/studio-applications", luna), 403, "COM-403");
        assertCode(http.get("/api/admin/studios", luna), 403, "COM-403");
        assertCode(post(luna, "/api/admin/studio-applications/" + applicationId + "/approve", null), 403, "COM-403");
        assertCode(
                post(luna, "/api/admin/studio-applications/" + applicationId + "/reject", "{\"reason\":\"x\"}"),
                403,
                "COM-403");
        assertCode(post(luna, "/api/admin/studios/public-1/revoke", "{\"reason\":\"x\"}"), 403, "COM-403");
        assertThat(http.get("/api/me/studio", luna).body()).contains("\"status\":\"PENDING\"");
    }

    @Test
    void aDemotedAdminIsRefusedAtOnceDespiteTheSessionSnapshot() {
        // KI-005: the session's ROLE_ADMIN is a login-time snapshot; /api/admin/** re-reads the stored role.
        assertThat(http.get("/api/admin/studios", admin).statusCode()).isEqualTo(200);
        jdbc.update("update loft.users set role = 'USER' where google_subject = 'dev:owner@example.com'");

        assertCode(http.get("/api/admin/studios", admin), 403, "COM-403");
    }

    @Test
    void deletedAccountsShowWithANullNameAndTagOnTheAdminLists() {
        // Ruling R23: the studio keeps member ids only; once the account is gone the admin still sees the row.
        String luna = http.devLogin("luna@example.com", "루나");
        String sol = http.devLogin("sol@example.com", "솔라");
        String lunaId = users.findByGoogleSubject("dev:luna@example.com")
                .orElseThrow()
                .id()
                .value();
        String solId = users.findByGoogleSubject("dev:sol@example.com")
                .orElseThrow()
                .id()
                .value();
        String pending = group(
                ID,
                post(luna, "/api/studio-applications", application("남은 신청", "")).body());
        String solApplication = group(
                ID,
                post(sol, "/api/studio-applications", application("솔라의 방", "")).body());
        String studioId = group(
                STUDIO_ID,
                post(admin, "/api/admin/studio-applications/" + solApplication + "/approve", null)
                        .body());

        assertThat(send(luna, "DELETE", "/api/me", null).statusCode()).isEqualTo(204);
        assertThat(send(sol, "DELETE", "/api/me", null).statusCode()).isEqualTo(204);

        assertThat(http.get("/api/admin/studio-applications", admin).body())
                .matches("\\[\\{\"id\":\"" + pending + "\",\"applicant\":\\{\"userId\":\"" + lunaId
                        + "\",\"name\":null,\"tag\":null},\"name\":\"남은 신청\",\"intro\":\"\",\"submittedAt\":"
                        + TIME + "}]");
        assertThat(http.get("/api/studios/" + studioId, admin).body())
                .contains("\"owner\":{\"name\":null,\"tag\":null}");
        assertThat(http.get("/api/admin/studios", admin).body())
                .contains("{\"id\":\"" + studioId + "\",\"kind\":\"ALLOCATED\",\"floor\":2,\"slot\":1,"
                        + "\"name\":\"솔라의 방\",\"owner\":{\"userId\":\"" + solId
                        + "\",\"name\":null,\"tag\":null},\"locked\":false,\"allocatedAt\":");
    }

    @Test
    void studioCallsAreRateLimitedPerUser() {
        // Same per-user limits as M3's endpoints (@RateLimited): applying 5 times in 10 minutes, failed calls included.
        String luna = http.devLogin("luna@example.com", "루나");
        assertThat(post(luna, "/api/studio-applications", application("방", "")).statusCode())
                .isEqualTo(201);
        for (int i = 0; i < 4; i++) {
            assertCode(post(luna, "/api/studio-applications", application("방", "")), 409, "STU-008");
        }

        HttpResponse<String> limited = post(luna, "/api/studio-applications", application("방", ""));

        assertCode(limited, 429, "COM-429");
        assertThat(limited.headers().firstValue("Retry-After")).isPresent();
        // Another user's budget is untouched.
        String sol = http.devLogin("sol@example.com", "솔라");
        assertThat(post(sol, "/api/studio-applications", application("방", "")).statusCode())
                .isEqualTo(201);
    }

    @Test
    void passwordsNeverReachResponsesOrLogs(CapturedOutput output) {
        String luna = http.devLogin("luna@example.com", "루나");
        String applicationId = group(
                ID, post(luna, "/api/studio-applications", application("방", "")).body());
        post(admin, "/api/admin/studio-applications/" + applicationId + "/approve", null);
        String good = "pw-Good-7151";
        String tooLong = "pw-TooLong-" + "x".repeat(30);

        HttpResponse<String> locked = put(luna, "/api/me/studio/lock", "{\"password\":\"" + good + "\"}");
        HttpResponse<String> refused = put(luna, "/api/me/studio/lock", "{\"password\":\"" + tooLong + "\"}");
        HttpResponse<String> malformed = put(luna, "/api/me/studio/lock", "{\"password\":\"" + good + "\"");

        assertThat(locked.statusCode()).isEqualTo(204);
        assertCode(refused, 400, "STU-011");
        assertCode(malformed, 400, "COM-400");
        for (HttpResponse<String> response : java.util.List.of(locked, refused, malformed)) {
            assertThat(response.body()).doesNotContain(good).doesNotContain(tooLong);
        }
        assertThat(http.get("/api/me/studio", luna).body()).doesNotContain(good);
        assertThat(output.getAll()).doesNotContain(good).doesNotContain(tooLong);
    }

    private HttpResponse<String> post(String session, String path, String body) {
        return send(session, "POST", path, body);
    }

    private HttpResponse<String> put(String session, String path, String body) {
        return send(session, "PUT", path, body);
    }

    private HttpResponse<String> send(String session, String method, String path, String body) {
        return http.send(method, path, session, body, true);
    }

    private static String application(String name, String intro) {
        return "{\"name\":\"" + name.replace("\n", "\\n") + "\",\"intro\":\"" + intro.replace("\n", "\\n") + "\"}";
    }

    private static String group(Pattern pattern, String body) {
        Matcher matcher = pattern.matcher(body);
        assertThat(matcher.find()).as("%s in %s", pattern, body).isTrue();
        return matcher.group(1);
    }

    static void assertCode(HttpResponse<String> response, int status, String code) {
        assertThat(response.statusCode()).as(response.body()).isEqualTo(status);
        assertThat(response.body()).contains("\"code\":\"" + code + "\"");
    }
}
