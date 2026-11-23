package com.jeeklee.loft.api.realtime;

import com.jeeklee.loft.notification.domain.model.notification.FriendRequestState;
import com.jeeklee.loft.notification.domain.model.notification.NotificationKind;
import com.jeeklee.loft.notification.domain.model.notification.NotificationPayload;

import static org.assertj.core.api.Assertions.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jeeklee.loft.notification.application.service.NotificationWriter;
import com.jeeklee.loft.protocol.v1.ServerMessage;
import com.jeeklee.loft.support.*;
import java.sql.Timestamp;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@IntegrationTest
@ActiveProfiles("e2e")
class NotificationRealtimeIT {
    @LocalServerPort
    int port;

    @Autowired
    NotificationWriter writer;

    @Autowired
    com.jeeklee.loft.notification.application.service.NotificationService notifications;

    @Autowired
    PlatformTransactionManager manager;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    Clock clock;

    private final ObjectMapper json = new ObjectMapper();

    @Test
    void twoUnjoinedTabsReceiveOneAfterCommitPushAndReadCountAndRestIsPrivate() throws Exception {
        var http = new LoftHttp(port);
        String cookie = http.devLogin("notification-socket@example.com", "알림");
        UUID user = UUID.fromString(
                json.readTree(http.get("/api/me", cookie).body()).get("id").asText());
        String otherCookie = http.devLogin("notification-other@example.com", "다른알림");
        var tx = new TransactionTemplate(manager);
        var one = StudioTestClient.connect(port, cookie);
        var two = StudioTestClient.connect(port, cookie);
        var other = StudioTestClient.connect(port, otherCookie);
        try {
            tx.executeWithoutResult(s -> {
                writer.create(
                        user,
                        NotificationKind.STUDIO_APPROVED,
                        null,
                        new NotificationPayload.Studio("음악방", 2, 1, null),
                        "live:one");
                writer.create(
                        user,
                        NotificationKind.STUDIO_REJECTED,
                        null,
                        new NotificationPayload.Studio("음악방", null, null, "이유\n두 줄"),
                        "live:two");
                try {
                    one.assertNothing(ServerMessage::hasNotificationsChanged, 100);
                } catch (InterruptedException e) {
                    throw new RuntimeException(e);
                }
            });
            var message = one.next(ServerMessage::hasNotificationsChanged);
            assertThat(message.getSeq()).isZero();
            assertThat(message.getNotificationsChanged().getUpsertedCount()).isEqualTo(2);
            assertThat(message.getNotificationsChanged().getUnreadCount()).isEqualTo(2);
            assertThat(two.next(ServerMessage::hasNotificationsChanged).getNotificationsChanged())
                    .isEqualTo(message.getNotificationsChanged());
            one.assertNothing(ServerMessage::hasNotificationsChanged, 100);
            other.assertNothing(ServerMessage::hasNotificationsChanged, 100);
            var page = json.readTree(http.get("/api/me/notifications", cookie).body());
            assertThat(page.get("items").size()).isEqualTo(2);
            assertThat(page.get("unreadCount").asInt()).isEqualTo(2);
            String id = page.get("items").get(0).get("id").asText();
            assertThat(http.send("POST", "/api/me/notifications/read", otherCookie, "{\"ids\":[\"" + id + "\"]}", true)
                            .statusCode())
                    .isEqualTo(200);
            assertThat(json.readTree(http.get("/api/me/notifications", cookie).body())
                            .get("unreadCount")
                            .asInt())
                    .isEqualTo(2);
            var read = http.send(
                    "POST", "/api/me/notifications/read", cookie, "{\"ids\":[\"" + id + "\",\"unknown\"]}", true);
            assertThat(read.statusCode()).isEqualTo(200);
            assertThat(json.readTree(read.body()).get("unreadCount").asInt()).isEqualTo(1);
            for (var client : List.of(one, two)) {
                var changed =
                        client.next(ServerMessage::hasNotificationsChanged).getNotificationsChanged();
                assertThat(changed.getUpsertedCount()).isEqualTo(1);
                assertThat(changed.getUpserted(0).getId()).isEqualTo(id);
                assertThat(changed.getUpserted(0).getRead()).isTrue();
                assertThat(changed.getUnreadCount()).isEqualTo(1);
            }
            assertCode(http.get("/api/me/notifications?limit=wat", cookie), "NTF-002");
            assertCode(http.get("/api/me/notifications?limit=51", cookie), "NTF-002");
            assertCode(http.get("/api/me/notifications?before=bad", cookie), "NTF-002");
            assertCode(http.get("/api/me/notifications?before=" + id, otherCookie), "NTF-002");
            assertCode(http.send("POST", "/api/me/notifications/read", cookie, "{\"ids\":[]}", true), "NTF-001");
            assertThat(http.send("POST", "/api/me/notifications/read", cookie, "{\"ids\":[\"" + id + "\"]}", false)
                            .statusCode())
                    .isEqualTo(403);
            assertThat(http.get("/api/me/notifications", null).statusCode()).isEqualTo(401);
            tx.executeWithoutResult(s -> {
                writer.create(
                        user,
                        NotificationKind.STUDIO_APPROVED,
                        null,
                        new NotificationPayload.Studio("rollback", 2, 1, null),
                        "live:rollback");
                s.setRollbackOnly();
            });
            one.assertNothing(ServerMessage::hasNotificationsChanged, 150);
            two.assertNothing(ServerMessage::hasNotificationsChanged, 150);
        } finally {
            one.close();
            two.close();
            other.close();
        }
    }

    @Test
    void identityNamesAreCurrentAndDeletedActorsBecomeNullWhileTheirInboxIsRemoved() throws Exception {
        var http = new LoftHttp(port);
        String recipientCookie = http.devLogin("notification-names-reader@example.com", "읽는사람");
        String actorCookie = http.devLogin("notification-names-actor@example.com", "옛이름");
        UUID recipient = UUID.fromString(
                json.readTree(http.get("/api/me", recipientCookie).body())
                        .get("id")
                        .asText());
        UUID actor = UUID.fromString(
                json.readTree(http.get("/api/me", actorCookie).body()).get("id").asText());
        new TransactionTemplate(manager).executeWithoutResult(s -> {
            writer.create(
                    recipient,
                    NotificationKind.FRIEND_REQUEST_RECEIVED,
                    actor,
                    new NotificationPayload.FriendRequest(FriendRequestState.PENDING),
                    "names:request");
            writer.create(
                    actor,
                    NotificationKind.STUDIO_APPROVED,
                    null,
                    new NotificationPayload.Studio("actor inbox", 2, 1, null),
                    "names:actor-inbox");
        });
        assertThat(json.readTree(http.get("/api/me/notifications", recipientCookie)
                                .body())
                        .path("items")
                        .get(0)
                        .path("actor")
                        .path("displayName")
                        .asText())
                .isEqualTo("옛이름");
        assertThat(http.send("PUT", "/api/me/nickname", actorCookie, "{\"name\":\"새이름\"}", true)
                        .statusCode())
                .isEqualTo(200);
        assertThat(json.readTree(http.get("/api/me/notifications", recipientCookie)
                                .body())
                        .path("items")
                        .get(0)
                        .path("actor")
                        .path("displayName")
                        .asText())
                .isEqualTo("새이름");
        assertThat(http.send("DELETE", "/api/me", actorCookie, null, true).statusCode())
                .isEqualTo(204);
        var deleted = json.readTree(
                        http.get("/api/me/notifications", recipientCookie).body())
                .path("items")
                .get(0)
                .path("actor");
        assertThat(deleted.path("userId").asText()).isEqualTo(actor.toString());
        assertThat(deleted.get("displayName").isNull()).isTrue();
        assertThat(deleted.get("tag").isNull()).isTrue();
        assertThat(notifications.page(actor, null, 20).items()).isEmpty();
    }

    private String seed(UUID recipient, NotificationKind kind, Instant at, boolean read) {
        String id = UUID.randomUUID().toString();
        boolean friend = kind == NotificationKind.FRIEND_REQUEST_RECEIVED;
        jdbc.update(
                "insert into loft.notification(id,recipient_id,kind,actor_id,payload,dedupe_key,created_at,read_at) values (?,?,?,?,cast(? as jsonb),?,?,?)",
                id,
                recipient,
                kind.name(),
                friend ? UUID.randomUUID() : null,
                friend
                        ? "{\"state\":\"PENDING\"}"
                        : "{\"studioName\":\"seed\",\"floor\":2,\"slot\":1,\"reason\":\"reason\"}",
                "filter:" + id,
                Timestamp.from(at),
                read ? Timestamp.from(clock.instant()) : null);
        return id;
    }

    @Test
    void unreadStudioFilterFindsApprovalHiddenBehindTwentyOneFriendItems() throws Exception {
        var http = new LoftHttp(port);
        String cookie = http.devLogin("filter-hidden@example.com", "필터");
        UUID user = UUID.fromString(
                json.readTree(http.get("/api/me", cookie).body()).path("id").asText());
        String approval =
                seed(user, NotificationKind.STUDIO_APPROVED, clock.instant().minus(Duration.ofDays(2)), false);
        for (int i = 0; i < 21; i++)
            seed(user, NotificationKind.FRIEND_REQUEST_RECEIVED, clock.instant().minusSeconds(i), false);
        seed(user, NotificationKind.STUDIO_REJECTED, clock.instant().minus(Duration.ofDays(3)), true);
        seed(UUID.randomUUID(), NotificationKind.STUDIO_REVOKED, clock.instant().minus(Duration.ofDays(4)), false);
        seed(user, NotificationKind.STUDIO_REVOKED, clock.instant().minus(Duration.ofDays(31)), false);
        assertThat(json.readTree(http.get("/api/me/notifications", cookie).body())
                        .path("items")
                        .size())
                .isEqualTo(20);
        var response = http.get("/api/me/notifications?filter=unread-studio", cookie);
        assertThat(response.statusCode()).isEqualTo(200);
        var page = json.readTree(response.body());
        assertThat(page.path("items").size()).isEqualTo(1);
        assertThat(page.path("items").get(0).path("id").asText()).isEqualTo(approval);
        assertThat(page.path("unreadCount").asInt()).isEqualTo(22);
        assertThat(page.get("nextBefore").isNull()).isTrue();
        for (String query : List.of(
                "filter=unknown",
                "filter=",
                "filter=unread-studio&limit=20",
                "filter=unread-studio&limit=",
                "filter=unread-studio&before=" + approval,
                "filter=unread-studio&before="))
            assertCode(http.get("/api/me/notifications?" + query, cookie), "NTF-002");
    }

    @Test
    void unreadStudioFilterOrdersMoreThanTwentyOldestFirstAndUsesUnreadIndex() throws Exception {
        var http = new LoftHttp(port);
        String cookie = http.devLogin("filter-order@example.com", "순서");
        UUID user = UUID.fromString(
                json.readTree(http.get("/api/me", cookie).body()).path("id").asText());
        List<String> expected = new ArrayList<>();
        var kinds = List.of(
                NotificationKind.STUDIO_APPROVED, NotificationKind.STUDIO_REJECTED, NotificationKind.STUDIO_REVOKED);
        for (int i = 0; i < 25; i++)
            expected.add(seed(
                    user,
                    kinds.get(i % 3),
                    clock.instant().minus(Duration.ofDays(2)).plusSeconds(i),
                    false));
        jdbc.update(
                "insert into loft.notification(id,recipient_id,kind,payload,dedupe_key,created_at,read_at) select md5('filter-read:'||i)::uuid::text,?,'STUDIO_APPROVED','{\"studioName\":\"read\"}'::jsonb,'filter-read:'||i,?,? from generate_series(1,6000) i",
                user,
                Timestamp.from(clock.instant()),
                Timestamp.from(clock.instant()));
        jdbc.execute("analyze loft.notification");
        var page = json.readTree(
                http.get("/api/me/notifications?filter=unread-studio", cookie).body());
        List<String> actual = new ArrayList<>();
        page.path("items").forEach(item -> actual.add(item.path("id").asText()));
        assertThat(actual).containsExactlyElementsOf(expected);
        assertThat(page.get("nextBefore").isNull()).isTrue();
        String plan = String.join(
                "\n",
                jdbc.queryForList(
                        "explain (costs off) select * from loft.notification where recipient_id=? and read_at is null and kind in ('STUDIO_APPROVED','STUDIO_REJECTED','STUDIO_REVOKED') and created_at>? order by created_at asc,id asc limit 51",
                        String.class,
                        user,
                        Timestamp.from(clock.instant().minus(Duration.ofDays(30)))));
        System.out.println("Unread studio EXPLAIN:\n" + plan);
        assertThat(plan).contains("notification_unread_idx");
    }

    @Test
    @ExtendWith(OutputCaptureExtension.class)
    void unreadStudioFilterCapsAtFiftyAndLogs(CapturedOutput output) throws Exception {
        var http = new LoftHttp(port);
        String cookie = http.devLogin("filter-cap@example.com", "상한");
        UUID user = UUID.fromString(
                json.readTree(http.get("/api/me", cookie).body()).path("id").asText());
        List<String> expected = new ArrayList<>();
        for (int i = 0; i < 55; i++)
            expected.add(seed(
                    user,
                    NotificationKind.STUDIO_APPROVED,
                    clock.instant().minus(Duration.ofDays(1)).plusSeconds(i),
                    false));
        var page = json.readTree(
                http.get("/api/me/notifications?filter=unread-studio", cookie).body());
        List<String> actual = new ArrayList<>();
        page.path("items").forEach(item -> actual.add(item.path("id").asText()));
        assertThat(actual).containsExactlyElementsOf(expected.subList(0, 50));
        assertThat(page.path("unreadCount").asInt()).isEqualTo(55);
        assertThat(page.get("nextBefore").isNull()).isTrue();
        assertThat(output).contains("Unread studio notifications capped at 50");
    }

    private void assertCode(java.net.http.HttpResponse<String> response, String code) throws Exception {
        assertThat(response.statusCode()).isEqualTo(400);
        assertThat(json.readTree(response.body()).get("code").asText()).isEqualTo(code);
    }
}
