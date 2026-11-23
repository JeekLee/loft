package com.jeeklee.loft.api.realtime;

import static com.jeeklee.loft.message.MessageItSupport.assertError;
import static org.assertj.core.api.Assertions.*;

import com.jeeklee.loft.message.MessageItSupport;
import com.jeeklee.loft.message.MessageItSupport.Login;
import com.jeeklee.loft.message.application.service.MessageService;
import com.jeeklee.loft.message.domain.model.common.UserId;
import com.jeeklee.loft.protocol.v1.ServerMessage;
import com.jeeklee.loft.support.*;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

/**
 * Ruling R4 with {@code loft.features.messages=false} (the production default until LAUNCH): every message endpoint is
 * an unknown path and no {@code MessagesChanged} reaches a socket. Same properties as {@code ModerationFeatureFlagIT}
 * so both share one cached context (KI-008).
 */
@IntegrationTest
@ActiveProfiles("e2e")
@TestPropertySource(
        properties = {
            "loft.identity.admin-bootstrap.email=owner@example.com",
            "loft.features.voice=false",
            "loft.features.messages=false"
        })
class MessageFeatureFlagIT {
    @LocalServerPort
    int port;

    @Autowired
    MessageService messages;

    @Autowired
    org.springframework.jdbc.core.JdbcTemplate jdbc;

    @Autowired
    com.jeeklee.loft.gathering.application.service.GatheringCreation gatheringCreation;

    @Autowired
    com.jeeklee.loft.studio.application.service.StudioApplicationService applications;

    @Autowired
    com.jeeklee.loft.studio.application.service.StudioAllocationService allocation;

    @Autowired
    java.time.Clock clock;

    @Autowired
    com.jeeklee.loft.message.application.service.GatheringInvitations invitations;

    @Test
    void takedownAlsoRedactsRetainedInboxRowsWhileMessagesAreOff() {
        var api = new MessageItSupport(new LoftHttp(port));
        var owner = api.login("redact-off-owner@example.com", "이전주인");
        var friend = api.login("redact-off-friend@example.com", "이전친구");
        String gathering = UUID.randomUUID().toString();
        assertThat(invitations.send(owner.id(), gathering, "숨길 제목", java.util.List.of(friend.id())))
                .isOne();
        String message =
                jdbc.queryForObject("select id from loft.message where gathering_id=?", String.class, gathering);
        String payload = "{\"conversationId\":\"c\",\"count\":1,\"lastMessageId\":\"" + message
                + "\",\"preview\":\"이벤트 초대: 숨길 제목\"}";
        jdbc.update(
                "insert into loft.notification(id,recipient_id,kind,actor_id,payload,dedupe_key,created_at) values (?,?,'MESSAGE_RECEIVED',?,cast(? as jsonb),?,now())",
                UUID.randomUUID().toString(),
                friend.id(),
                owner.id(),
                payload,
                "message:" + message);
        invitations.redact(gathering);
        assertThat(jdbc.queryForObject(
                        "select payload->>'preview' from loft.notification where recipient_id=?",
                        String.class,
                        friend.id()))
                .isEqualTo("이벤트 초대");
    }

    @Test
    void gatheringCreationWithMessagesOffNeverInvitesFriends() {
        var http = new LoftHttp(port);
        var api = new MessageItSupport(http);
        var admin = api.login("owner@example.com", "사장님");
        var owner = api.login("invite-off-owner@example.com", "초대주인");
        var friend = api.login("invite-off-friend@example.com", "초대친구");
        var studio = allocation
                .approve(
                        applications.submit(
                                new com.jeeklee.loft.studio.domain.model.common.MemberId(
                                        owner.id().toString()),
                                "초대방",
                                ""),
                        new com.jeeklee.loft.studio.domain.model.common.MemberId(
                                admin.id().toString()))
                .studioId()
                .value();
        jdbc.update(
                "insert into loft.social_friendships(user_low,user_high,created_at) values (least(?::uuid,?::uuid),greatest(?::uuid,?::uuid),now())",
                owner.id(),
                friend.id(),
                owner.id(),
                friend.id());
        var created = gatheringCreation.create(
                owner.id(),
                studio,
                false,
                new com.jeeklee.loft.gathering.application.service.GatheringCommand(
                        "공연",
                        com.jeeklee.loft.gathering.domain.model.gathering.GatheringKind.PERFORMANCE,
                        "",
                        java.time.LocalDate.now(clock.withZone(java.time.ZoneId.of("Asia/Seoul")))
                                .plusDays(1),
                        "21:00",
                        "22:00",
                        true,
                        UUID.randomUUID()));
        assertThat(created.invitedCount()).isZero();
        assertThat(created.notifyFriends()).isFalse();
        assertThat(jdbc.queryForObject("select count(*) from loft.message", Integer.class))
                .isZero();
    }

    @Test
    void everyEndpointIs404AndNothingIsPushed() throws Exception {
        var http = new LoftHttp(port);
        var api = new MessageItSupport(http);
        Login luna = api.login("msg-off-luna@example.com", "꺼진루나");
        Login sol = api.login("msg-off-sol@example.com", "꺼진솔라");
        String some = UUID.randomUUID().toString();
        assertError(api.conversations(luna), 404, "COM-404");
        assertError(api.thread(luna, some), 404, "COM-404");
        assertError(api.withUser(luna, sol.id()), 404, "COM-404");
        assertError(api.send(luna, sol.id(), "hi"), 404, "COM-404");
        assertError(api.read(luna, some, some), 404, "COM-404");
        assertError(api.recipient(luna, sol.handle()), 404, "COM-404");
        assertError(http.get("/api/me/message-settings", luna.cookie()), 404, "COM-404");
        assertError(api.receive(luna, "NOBODY"), 404, "COM-404");
        assertError(
                http.send("POST", "/api/me/messages/" + some + "/report", luna.cookie(), "{\"reason\":\"SPAM\"}", true),
                404,
                "COM-404");
        assertThat(http.get("/api/me", luna.cookie()).statusCode()).isEqualTo(200);

        // Even a committed change (only reachable in-process while off) pushes nothing.
        var lunaTab = StudioTestClient.connect(port, luna.cookie());
        var solTab = StudioTestClient.connect(port, sol.cookie());
        try {
            messages.send(
                    new UserId(luna.id()),
                    sol.id().toString(),
                    "hi",
                    UUID.randomUUID().toString());
            lunaTab.assertNothing(ServerMessage::hasMessagesChanged, 200);
            solTab.assertNothing(ServerMessage::hasMessagesChanged, 200);
            // M22 N: nor does it create a MESSAGE_RECEIVED item (ruling R4: none can be created while off).
            solTab.assertNothing(ServerMessage::hasNotificationsChanged, 100);
            assertThat(jdbc.queryForObject(
                            "select count(*) from loft.notification where kind='MESSAGE_RECEIVED'", Integer.class))
                    .isZero();
        } finally {
            lunaTab.close();
            solTab.close();
        }
    }

    /**
     * Kill switch (final review web m4, server half): message items left from while the flag was on are neither listed
     * nor counted, so a web build without 쪽지 never shows a bell count it cannot clear.
     */
    @Test
    void messageItemsLeftFromBeforeAreNeitherListedNorCounted() throws Exception {
        var http = new LoftHttp(port);
        var api = new MessageItSupport(http);
        Login luna = api.login("msg-kill-luna@example.com", "스위치루나");
        Login sol = api.login("msg-kill-sol@example.com", "스위치솔라");
        assertThat(http.send("POST", "/api/friends/requests", luna.cookie(), "{\"userId\":\"" + sol.id() + "\"}", true)
                        .statusCode())
                .isEqualTo(201);
        jdbc.update(
                "insert into loft.notification(id,recipient_id,kind,actor_id,payload,dedupe_key,created_at) values (?,?,'MESSAGE_RECEIVED',?,cast(? as jsonb),?,now())",
                UUID.randomUUID().toString(),
                sol.id(),
                luna.id(),
                "{\"conversationId\":\"" + UUID.randomUUID()
                        + "\",\"count\":1,\"preview\":\"켜져 있을 때\",\"lastMessageId\":\"" + UUID.randomUUID() + "\"}",
                "message:" + UUID.randomUUID());

        var page = new com.fasterxml.jackson.databind.ObjectMapper()
                .readTree(http.get("/api/me/notifications", sol.cookie()).body());
        assertThat(page.path("items")).hasSize(1);
        assertThat(page.path("items").get(0).path("kind").asText()).isEqualTo("FRIEND_REQUEST_RECEIVED");
        assertThat(page.path("unreadCount").asLong()).isEqualTo(1);
    }
}
