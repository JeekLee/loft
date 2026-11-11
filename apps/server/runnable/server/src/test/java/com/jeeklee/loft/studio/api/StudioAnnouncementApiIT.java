package com.jeeklee.loft.studio.api;

import static com.jeeklee.loft.studio.api.StudioApiIT.assertCode;
import static org.assertj.core.api.Assertions.*;

import com.fasterxml.jackson.databind.*;
import com.jeeklee.loft.studio.application.service.StudioAnnouncementRetention;
import com.jeeklee.loft.support.*;
import com.jeeklee.loft.world.application.port.StudioDirectory;
import java.net.http.HttpResponse;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.*;

@IntegrationTest
@ActiveProfiles("e2e")
@TestPropertySource(properties = "loft.identity.admin-bootstrap.email=owner@example.com")
class StudioAnnouncementApiIT {
    @LocalServerPort
    int port;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    StudioDirectory directory;

    @Autowired
    Clock clock;

    @Autowired
    StudioAnnouncementRetention retention;

    @Autowired
    org.springframework.scheduling.annotation.ScheduledAnnotationBeanPostProcessor scheduled;

    @Autowired
    com.jeeklee.loft.studio.application.repository.StudioRepository studios;

    @Autowired
    com.jeeklee.loft.studio.application.service.StudioAllocationService allocation;

    @Autowired
    org.springframework.transaction.PlatformTransactionManager transactions;

    @Test
    void dailyPurgeIsRegisteredWithSpring() {
        assertThat(scheduled.getScheduledTasks())
                .anyMatch(task -> task.getTask().getRunnable().toString().contains("StudioAnnouncementCleanup.purge"));
    }

    @Test
    void rowLockRefreshesPreLockOwnershipReadAfterConcurrentReturn() throws Exception {
        var http = new LoftHttp(port);
        String admin = http.devLogin("owner@example.com", "사장님");
        String owner = http.devLogin("announcement-return-race@example.com", "주인");
        String id = StudioDesignApiIT.allocate(http, admin, owner);
        var studioId = new com.jeeklee.loft.studio.domain.model.StudioId(id);
        var ownerId = new com.jeeklee.loft.studio.domain.model.MemberId(
                jdbc.queryForObject("select owner_id from loft.studio where id=?", String.class, id));
        var transaction = new org.springframework.transaction.support.TransactionTemplate(transactions);
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            transaction.executeWithoutResult(status -> {
                assertThat(studios.findById(studioId).orElseThrow().active()).isTrue();
                var returned = executor.submit(() -> allocation.returnStudio(ownerId));
                try {
                    returned.get(10, TimeUnit.SECONDS);
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
                assertThat(studios.lockById(studioId).orElseThrow().active()).isFalse();
            });
        }
    }

    private final ObjectMapper json = new ObjectMapper();

    static String payload(boolean pinned) {
        LocalDate today = LocalDate.now(com.jeeklee.loft.studio.domain.model.AnnouncementDates.ZONE);
        return "{\"title\":\"공지\",\"body\":\"내용\",\"startDate\":\"" + today + "\",\"endDate\":\"" + today
                + "\",\"pinned\":" + pinned + "}";
    }

    @Test
    void adminStudioListCountsActiveAndScheduledButNotTakenDown() throws Exception {
        var http = new LoftHttp(port);
        String admin = http.devLogin("owner@example.com", "사장님");
        String owner = http.devLogin("announcement-count@example.com", "개수주인");
        String studio = StudioDesignApiIT.allocate(http, admin, owner);
        var created = http.send("POST", "/api/me/studio/announcements", owner, payload(false), true);
        assertThat(created.statusCode()).isEqualTo(201);
        var tomorrow = java.time.LocalDate.now(com.jeeklee.loft.studio.domain.model.AnnouncementDates.ZONE)
                .plusDays(1)
                .toString();
        var scheduled = json.readTree(payload(false));
        ((com.fasterxml.jackson.databind.node.ObjectNode) scheduled)
                .put("startDate", tomorrow)
                .put("endDate", tomorrow);
        assertThat(http.send("POST", "/api/me/studio/announcements", owner, scheduled.toString(), true)
                        .statusCode())
                .isEqualTo(201);
        assertThat(adminCount(http, admin, studio)).isEqualTo(2);
        String id = json.readTree(created.body()).get("id").asText();
        assertThat(http.send(
                                "POST",
                                "/api/admin/studios/" + studio + "/announcements/" + id + "/take-down",
                                admin,
                                "{\"version\":0}",
                                true)
                        .statusCode())
                .isEqualTo(200);
        assertThat(adminCount(http, admin, studio)).isEqualTo(1);
    }

    private long adminCount(LoftHttp http, String admin, String studio) throws Exception {
        for (var row : json.readTree(http.get("/api/admin/studios", admin).body())) {
            if (row.get("id").asText().equals(studio))
                return row.path("announcementCount").asLong(-1);
        }
        throw new AssertionError("Studio missing from admin list");
    }

    @Test
    void restAuthorityVersionRevisionAndPublicAdmin() throws Exception {
        var http = new LoftHttp(port);
        String admin = http.devLogin("owner@example.com", "사장님");
        String owner = http.devLogin("announcement-owner@example.com", "공지주인");
        String other = http.devLogin("announcement-other@example.com", "다른사람");
        String studio = StudioDesignApiIT.allocate(http, admin, owner);
        String base = "/api/me/studio/announcements";
        assertCode(http.send("POST", base, other, payload(false), true), 403, "STU-012");
        assertCode(http.send("POST", base, owner, payload(false), false), 403, "COM-403");
        var created = http.send("POST", base, owner, payload(true), true);
        assertThat(created.statusCode()).isEqualTo(201);
        var item = json.readTree(created.body());
        String id = item.get("id").asText();
        assertThat(item.get("state").asText()).isEqualTo("ACTIVE");
        assertThat(item.get("endedAt").isNull()).isTrue();
        assertThat(directory.find(studio).orElseThrow().info().announcementsRevision())
                .isEqualTo(1);
        assertThat(json.readTree(http.get(base, owner).body()).get("items")).hasSize(1);
        String visitor = "/api/studios/" + studio + "/announcements";
        var read = json.readTree(http.get(visitor, owner).body());
        assertThat(read.get("revision").asLong()).isEqualTo(1);
        assertThat(read.get("nextChangeAt").isNull()).isFalse();
        assertThat(http.get(visitor, other).statusCode()).isEqualTo(403);
        assertThat(http.get(visitor, admin).statusCode()).isEqualTo(403);
        String allocatedAdmin = "/api/admin/studios/" + studio + "/announcements";
        assertThat(http.get(allocatedAdmin, admin).statusCode()).isEqualTo(200);
        assertCode(http.send("POST", allocatedAdmin, admin, payload(false), true), 409, "STU-032");
        assertCode(
                http.send(
                        "PUT", allocatedAdmin + "/" + id, admin, payload(false).replace("}", ",\"version\":0}"), true),
                409,
                "STU-032");
        assertCode(http.send("POST", base + "/" + id + "/take-down", owner, "{\"version\":1}", true), 409, "STU-039");
        assertThat(http.send("POST", allocatedAdmin + "/" + id + "/take-down", admin, "{\"version\":0}", true)
                        .statusCode())
                .isEqualTo(200);
        assertThat(directory.find(studio).orElseThrow().info().announcementsRevision())
                .isEqualTo(2);
        var ended = json.readTree(http.get(base, owner).body());
        assertThat(ended.get("items")).isEmpty();
        assertThat(ended.get("ended")).hasSize(1);
        assertThat(http.send("PUT", base + "/" + id, owner, payload(false).replace("}", ",\"version\":1}"), true)
                        .statusCode())
                .isEqualTo(200);
        String pub = "/api/admin/studios/public-1/announcements";
        var publicCreated = http.send("POST", pub, admin, payload(false), true);
        assertThat(publicCreated.statusCode()).isEqualTo(201);
        String publicId = json.readTree(publicCreated.body()).get("id").asText();
        assertCode(
                http.send("POST", base + "/" + publicId + "/take-down", owner, "{\"version\":0}", true),
                404,
                "STU-038");
        assertThat(http.get("/api/studios/public-1/announcements", admin).statusCode())
                .isEqualTo(200);
        assertThat(http.get("/api/studios/public-1/announcements", other).statusCode())
                .isEqualTo(403);
        assertThat(http.get("/api/admin/studio-announcements", admin).body()).contains("\"activeCount\":1");
        assertCode(
                http.send("POST", base + "/" + UUID.randomUUID() + "/take-down", owner, "{\"version\":0}", true),
                404,
                "STU-038");
    }

    @Test
    void concurrentTenthEleventhAndConcurrentPinsAreSerializedByStudioRow() throws Exception {
        var http = new LoftHttp(port);
        String admin = http.devLogin("owner@example.com", "사장님");
        String owner = http.devLogin("announcement-race@example.com", "경쟁주인");
        String studio = StudioDesignApiIT.allocate(http, admin, owner);
        String base = "/api/me/studio/announcements";
        for (int i = 0; i < 9; i++)
            assertThat(http.send("POST", base, owner, payload(false), true).statusCode())
                    .isEqualTo(201);
        race(http, base, owner, false, "STU-033");
        assertThat(jdbc.queryForObject(
                        "select count(*) from loft.studio_announcement where studio_id=?", Integer.class, studio))
                .isEqualTo(10);
        assertThat(directory.find(studio).orElseThrow().info().announcementsRevision())
                .isEqualTo(10);
        jdbc.update("delete from loft.studio_announcement where studio_id=?", studio);
        race(http, base, owner, true, "STU-034");
        assertThat(jdbc.queryForObject(
                        "select count(*) from loft.studio_announcement where studio_id=? and pinned",
                        Integer.class,
                        studio))
                .isEqualTo(1);
    }

    private static void race(LoftHttp http, String base, String owner, boolean pinned, String code) throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            Callable<HttpResponse<String>> write = () -> {
                start.await();
                return http.send("POST", base, owner, payload(pinned), true);
            };
            var first = executor.submit(write);
            var second = executor.submit(write);
            start.countDown();
            var replies = List.of(first.get(20, TimeUnit.SECONDS), second.get(20, TimeUnit.SECONDS));
            assertThat(replies.stream().map(HttpResponse::statusCode)).containsExactlyInAnyOrder(201, 409);
            assertThat(replies.stream()
                            .filter(r -> r.statusCode() == 409)
                            .findFirst()
                            .orElseThrow()
                            .body())
                    .contains(code);
        }
    }

    @Test
    void returnRevokeOwnerDeletionAndReallocationClearAnnouncements() throws Exception {
        var http = new LoftHttp(port);
        String admin = http.devLogin("owner@example.com", "사장님");
        String owner = http.devLogin("announcement-lifecycle@example.com", "생애주인");
        String studio = StudioDesignApiIT.allocate(http, admin, owner);
        assertThat(http.send("POST", "/api/me/studio/announcements", owner, payload(false), true)
                        .statusCode())
                .isEqualTo(201);
        assertThat(http.send("POST", "/api/me/studio/return", owner, null, true).statusCode())
                .isEqualTo(204);
        assertEmpty(studio);
        String next = StudioDesignApiIT.allocate(http, admin, owner);
        assertThat(next).isNotEqualTo(studio);
        assertEmpty(next);
        assertThat(directory.find(next).orElseThrow().info().announcementsRevision())
                .isZero();
        assertThat(http.send("POST", "/api/me/studio/announcements", owner, payload(false), true)
                        .statusCode())
                .isEqualTo(201);
        assertThat(http.send("POST", "/api/admin/studios/" + next + "/revoke", admin, "{\"reason\":\"회수\"}", true)
                        .statusCode())
                .isEqualTo(204);
        assertEmpty(next);
        String last = StudioDesignApiIT.allocate(http, admin, owner);
        assertThat(http.send("POST", "/api/me/studio/announcements", owner, payload(false), true)
                        .statusCode())
                .isEqualTo(201);
        assertThat(http.send("DELETE", "/api/me", owner, null, true).statusCode())
                .isEqualTo(204);
        assertEmpty(last);
    }

    private void assertEmpty(String studio) {
        assertThat(jdbc.queryForObject(
                        "select count(*) from loft.studio_announcement where studio_id=?", Integer.class, studio))
                .isZero();
    }

    @Test
    void purgeAndManagementRetentionUseExclusiveThirtyDayCutoff() throws Exception {
        var http = new LoftHttp(port);
        String admin = http.devLogin("owner@example.com", "사장님");
        Instant now = clock.instant();
        for (int age : List.of(29, 31)) {
            jdbc.update(
                    "insert into loft.studio_announcement (id,studio_id,title,body,starts_at,ends_at,pinned,taken_down_at,version,created_at,updated_at) values (?::uuid,'public-1','과거','',?,?,false,null,0,?,?)",
                    UUID.randomUUID().toString(),
                    java.sql.Timestamp.from(now.minus(Duration.ofDays(age + 1))),
                    java.sql.Timestamp.from(now.minus(Duration.ofDays(age))),
                    java.sql.Timestamp.from(now.minus(Duration.ofDays(age + 1))),
                    java.sql.Timestamp.from(now));
        }
        var result = json.readTree(
                http.get("/api/admin/studios/public-1/announcements", admin).body());
        assertThat(result.get("ended")).hasSize(1);
        retention.purge();
        assertThat(jdbc.queryForObject("select count(*) from loft.studio_announcement", Integer.class))
                .isEqualTo(1);
    }
}
