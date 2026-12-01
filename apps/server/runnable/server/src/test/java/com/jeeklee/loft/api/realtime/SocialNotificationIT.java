package com.jeeklee.loft.api.realtime;

import static org.assertj.core.api.Assertions.*;

import com.fasterxml.jackson.databind.*;
import com.jeeklee.loft.protocol.v1.ServerMessage;
import com.jeeklee.loft.social.application.event.*;
import com.jeeklee.loft.social.application.service.SocialService;
import com.jeeklee.loft.social.domain.model.common.UserId;
import com.jeeklee.loft.support.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@IntegrationTest
@org.junit.jupiter.api.extension.ExtendWith(com.jeeklee.loft.support.NotificationOutboxTestDelivery.class)
@ActiveProfiles("e2e")
class SocialNotificationIT {
    @LocalServerPort
    int port;

    @Autowired
    SocialService social;

    @Autowired
    ApplicationEventPublisher events;

    @Autowired
    com.jeeklee.loft.social.application.port.IntegrationEvents facts;

    @Autowired
    PlatformTransactionManager manager;

    @Autowired
    JdbcTemplate jdbc;

    final ObjectMapper json = new ObjectMapper();
    LoftHttp http;
    String a, b, aid, bid;

    @BeforeEach
    void setup() throws Exception {
        http = new LoftHttp(port);
        String suffix = UUID.randomUUID().toString();
        a = http.devLogin("social-ntf-a-" + suffix + "@example.com", "친구가");
        b = http.devLogin("social-ntf-b-" + suffix + "@example.com", "친구나");
        aid = json.readTree(http.get("/api/me", a).body()).path("id").asText();
        bid = json.readTree(http.get("/api/me", b).body()).path("id").asText();
    }

    JsonNode inbox(String cookie) throws Exception {
        NotificationOutboxTestDelivery.awaitSettled(jdbc);
        var response = http.get("/api/me/notifications", cookie);
        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        return json.readTree(response.body()).path("items");
    }

    void send() {
        assertThat(http.send("POST", "/api/friends/requests", a, "{\"userId\":\"" + bid + "\"}", true)
                        .statusCode())
                .isEqualTo(201);
    }

    void action(String verb, String cookie, String other, String suffix, int code) {
        var response = http.send(verb, "/api/friends/requests/" + other + suffix, cookie, null, true);
        assertThat(response.statusCode()).as(response.body()).isEqualTo(code);
    }

    void state(String expected) throws Exception {
        NotificationOutboxTestDelivery.awaitSettled(jdbc);
        assertThat(inbox(b).get(0).at("/friendRequest/state").asText()).isEqualTo(expected);
    }

    @Test
    void declineIsPrivateRepeatedSendSilentAndCancelThenSendHasDistinctKey() throws Exception {
        var requester = StudioTestClient.connect(port, a);
        var recipient = StudioTestClient.connect(port, b);
        try {
            send();
            var first = recipient.next(ServerMessage::hasNotificationsChanged).getNotificationsChanged();
            assertThat(first.getUpsertedCount()).isEqualTo(1);
            assertThat(first.getUpserted(0).getActor().getUserId()).isEqualTo(aid);
            String id = inbox(b).get(0).path("id").asText();
            state("PENDING");
            action("POST", b, aid, "/decline", 204);
            assertThat(recipient
                            .next(ServerMessage::hasNotificationsChanged)
                            .getNotificationsChanged()
                            .getUpserted(0)
                            .getFriendRequestState()
                            .name())
                    .endsWith("DECLINED");
            state("DECLINED");
            requester.assertNothing(ServerMessage::hasNotificationsChanged, 150);
            assertThat(inbox(a)).isEmpty();
            assertThat(http.send("POST", "/api/friends/requests", a, "{\"userId\":\"" + bid + "\"}", true)
                            .statusCode())
                    .isEqualTo(200);
            action("DELETE", a, bid, "", 204);
            recipient.assertNothing(ServerMessage::hasNotificationsChanged, 150);
            send();
            recipient.next(ServerMessage::hasNotificationsChanged);
            assertThat(inbox(b)).hasSize(2);
            assertThat(inbox(b).get(0).path("id").asText()).isNotEqualTo(id);
            state("PENDING");
            assertThat(jdbc.queryForObject(
                            "select count(distinct dedupe_key) from loft.notification where recipient_id=?",
                            Integer.class,
                            UUID.fromString(bid)))
                    .isEqualTo(2);
        } finally {
            requester.close();
            recipient.close();
        }
    }

    @Test
    void acceptAndUnfriendAndMutualAutoAccept() throws Exception {
        send();
        action("POST", b, aid, "/accept", 200);
        state("ACCEPTED");
        assertThat(inbox(a).get(0).path("kind").asText()).isEqualTo("FRIEND_REQUEST_ACCEPTED");
        assertThat(inbox(a).get(0).at("/actor/userId").asText()).isEqualTo(bid);
        var before = inbox(b);
        assertThat(http.send("DELETE", "/api/friends/" + bid, a, null, true).statusCode())
                .isEqualTo(204);
        assertThat(inbox(b)).isEqualTo(before);
        send();
        assertThat(http.send("POST", "/api/friends/requests", b, "{\"userId\":\"" + aid + "\"}", true)
                        .body())
                .contains("FRIENDS");
        state("ACCEPTED");
        assertThat(inbox(a)).hasSize(2);
    }

    @Test
    void cancelAndBlockClosePendingRequests() throws Exception {
        send();
        action("DELETE", a, bid, "", 204);
        state("CANCELLED");
        send();
        var response = http.send("PUT", "/api/me/blocks/" + bid, a, null, true);
        assertThat(response.statusCode()).as(response.body()).isEqualTo(204);
        state("CANCELLED");
    }

    @Test
    void deletingRequesterCancelsSurvivingRecipientsItem() throws Exception {
        send();
        assertThat(http.send("DELETE", "/api/me", a, null, true).statusCode()).isEqualTo(204);
        state("CANCELLED");
        assertThat(inbox(b).get(0).at("/actor/displayName").isNull()).isTrue();
    }

    @Test
    void deletingRecipientDeletesInboxAndCancelsRequestWithoutInformingRequester() throws Exception {
        send();
        assertThat(http.send("DELETE", "/api/me", b, null, true).statusCode()).isEqualTo(204);
        assertThat(jdbc.queryForObject(
                        "select count(*) from loft.notification where recipient_id=?",
                        Integer.class,
                        UUID.fromString(bid)))
                .isZero();
        assertThat(inbox(a)).isEmpty();
    }

    @Test
    void oldRequestWithoutItemAndAlreadyDeletedInboxAreSafe() throws Exception {
        var now = java.time.Instant.parse("2026-11-01T00:00:00.123456Z");
        jdbc.update(
                "insert into loft.social_friend_requests(requester_id,addressee_id,status,created_at) values (?,?,'PENDING',?)",
                UUID.fromString(aid),
                UUID.fromString(bid),
                java.sql.Timestamp.from(now));
        action("POST", b, aid, "/decline", 204);
        assertThat(inbox(b)).isEmpty();
        action("DELETE", a, bid, "", 204);
        send();
        NotificationOutboxTestDelivery.awaitSettled(jdbc);
        jdbc.update("delete from loft.notification where recipient_id=?", UUID.fromString(bid));
        social.forget(UserId.of(aid));
        assertThat(inbox(b)).isEmpty();
    }

    @Test
    void closePreservesReadAndDuplicateCloseNeverOverwritesFinalState() throws Exception {
        send();
        String id = inbox(b).get(0).path("id").asText();
        assertThat(http.send("POST", "/api/me/notifications/read", b, "{\"ids\":[\"" + id + "\"]}", true)
                        .statusCode())
                .isEqualTo(200);
        var created = jdbc.queryForObject(
                        "select created_at from loft.social_friend_requests where requester_id=? and addressee_id=?",
                        java.sql.Timestamp.class,
                        UUID.fromString(aid),
                        UUID.fromString(bid))
                .toInstant();
        action("POST", b, aid, "/decline", 204);
        NotificationOutboxTestDelivery.awaitSettled(jdbc);
        var client = StudioTestClient.connect(port, b);
        try {
            new TransactionTemplate(manager).executeWithoutResult(status -> {
                facts.publish(new FriendRequestClosed(
                        UserId.of(aid), UserId.of(bid), created, FriendRequestClosed.Outcome.DECLINED));
                facts.publish(new FriendRequestClosed(
                        UserId.of(aid), UserId.of(bid), created, FriendRequestClosed.Outcome.CANCELLED));
            });
            state("DECLINED");
            assertThat(inbox(b).get(0).path("read").asBoolean()).isTrue();
            client.assertNothing(ServerMessage::hasNotificationsChanged, 150);
        } finally {
            client.close();
        }
    }

    @Test
    void notificationFailureKeepsSocialSendAndRetriesDelivery() throws Exception {
        jdbc.execute(
                "alter table loft.notification add constraint s2_force_failure check (kind <> 'FRIEND_REQUEST_RECEIVED')");
        try {
            assertThat(http.send("POST", "/api/friends/requests", a, "{\"userId\":\"" + bid + "\"}", true)
                            .statusCode())
                    .isEqualTo(201);
            assertThat(jdbc.queryForObject(
                            "select count(*) from loft.social_friend_requests where requester_id=?",
                            Integer.class,
                            UUID.fromString(aid)))
                    .isOne();
            org.awaitility.Awaitility.await()
                    .atMost(java.time.Duration.ofSeconds(5))
                    .untilAsserted(() -> assertThat(jdbc.queryForObject(
                                    "select count(*) from loft.integration_event_delivery where consumer_id='notification.friend-request-sent' and attempts > 0 and status='RETRY'",
                                    Integer.class))
                            .isOne());
            assertThat(jdbc.queryForObject("select count(*) from loft.notification", Integer.class))
                    .isZero();
        } finally {
            jdbc.execute("alter table loft.notification drop constraint s2_force_failure");
        }
        assertThat(inbox(b)).hasSize(1);
        state("PENDING");
        assertThat(jdbc.queryForObject("select count(*) from loft.notification", Integer.class))
                .isOne();
    }

    @Test
    void sendAndAcceptInOneTransactionDeliverOrderedStatesAndDuplicateAcceptedIsSilent() throws Exception {
        var requester = StudioTestClient.connect(port, a);
        var recipient = StudioTestClient.connect(port, b);
        try {
            var tx = new TransactionTemplate(manager);
            tx.executeWithoutResult(status -> {
                social.send(UserId.of(aid), UserId.of(bid), null);
                social.accept(UserId.of(bid), UserId.of(aid));
            });
            var received =
                    recipient.next(ServerMessage::hasNotificationsChanged).getNotificationsChanged();
            assertThat(received.getUpsertedCount()).isEqualTo(1);
            assertThat(received.getUpserted(0).getFriendRequestState().name()).endsWith("PENDING");
            var accepted =
                    recipient.next(ServerMessage::hasNotificationsChanged).getNotificationsChanged();
            assertThat(accepted.getUpsertedCount()).isEqualTo(1);
            assertThat(accepted.getUpserted(0).getId())
                    .isEqualTo(received.getUpserted(0).getId());
            assertThat(accepted.getUpserted(0).getFriendRequestState().name()).endsWith("ACCEPTED");
            assertThat(requester
                            .next(ServerMessage::hasNotificationsChanged)
                            .getNotificationsChanged()
                            .getUpsertedCount())
                    .isEqualTo(1);
            var at = jdbc.queryForObject(
                            "select created_at from loft.social_friendships where user_low=least(?::uuid,?::uuid) and user_high=greatest(?::uuid,?::uuid)",
                            java.sql.Timestamp.class,
                            aid,
                            bid,
                            aid,
                            bid)
                    .toInstant();
            tx.executeWithoutResult(
                    status -> facts.publish(new FriendRequestAccepted(UserId.of(aid), UserId.of(bid), at)));
            assertThat(inbox(a)).hasSize(1);
            requester.assertNothing(ServerMessage::hasNotificationsChanged, 100);
            recipient.assertNothing(ServerMessage::hasNotificationsChanged, 100);
        } finally {
            requester.close();
            recipient.close();
        }
    }

    @Test
    void duplicateEventsRollbackAndAfterCommitRecipientOnly() throws Exception {
        var requester = StudioTestClient.connect(port, a);
        var recipient = StudioTestClient.connect(port, b);
        try {
            var tx = new TransactionTemplate(manager);
            tx.executeWithoutResult(status -> {
                social.send(UserId.of(aid), UserId.of(bid), null);
                var request = jdbc.queryForObject(
                        "select created_at from loft.social_friend_requests where requester_id=? and addressee_id=?",
                        java.sql.Timestamp.class,
                        UUID.fromString(aid),
                        UUID.fromString(bid));
                facts.publish(new FriendRequestSent(UserId.of(aid), UserId.of(bid), request.toInstant()));
                try {
                    recipient.assertNothing(ServerMessage::hasNotificationsChanged, 100);
                } catch (InterruptedException e) {
                    throw new RuntimeException(e);
                }
            });
            assertThat(recipient
                            .next(ServerMessage::hasNotificationsChanged)
                            .getNotificationsChanged()
                            .getUpsertedCount())
                    .isEqualTo(1);
            assertThat(inbox(b)).hasSize(1);
            requester.assertNothing(ServerMessage::hasNotificationsChanged, 100);
            recipient.assertNothing(ServerMessage::hasNotificationsChanged, 100);
            tx.executeWithoutResult(status -> {
                social.cancel(UserId.of(aid), UserId.of(bid));
                status.setRollbackOnly();
            });
            state("PENDING");
            recipient.assertNothing(ServerMessage::hasNotificationsChanged, 100);
        } finally {
            requester.close();
            recipient.close();
        }
    }
}
