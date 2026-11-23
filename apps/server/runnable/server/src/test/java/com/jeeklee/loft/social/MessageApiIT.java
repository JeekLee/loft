package com.jeeklee.loft.social;

import static com.jeeklee.loft.social.MessageItSupport.*;
import static org.assertj.core.api.Assertions.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.jeeklee.loft.social.MessageItSupport.Login;
import com.jeeklee.loft.social.application.event.*;
import com.jeeklee.loft.social.application.service.MessageRetention;
import com.jeeklee.loft.support.*;
import java.sql.Timestamp;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

/** Ruling R10 over real HTTP (e2e profile, flag on): contract, refusals, privacy, concurrency, purge, deletion. */
@IntegrationTest
@ActiveProfiles("e2e")
class MessageApiIT {
    @LocalServerPort
    int port;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    CommittedEventRecorder committed;

    @Autowired
    MessageRetention retention;

    @Autowired
    Clock clock;

    LoftHttp http;
    MessageItSupport api;

    @BeforeEach
    void setUp() {
        http = new LoftHttp(port);
        api = new MessageItSupport(http);
    }

    private int n;

    private Login user(String name) {
        return api.login("msg-" + UUID.randomUUID() + "@example.com", name + (n++));
    }

    @Test
    void sendReadListThreadAndSettingsFollowTheContract() {
        Login luna = user("루나");
        Login sol = user("솔라");
        String clientId = UUID.randomUUID().toString();

        var first = api.send(luna, sol.id(), "안녕\n<b>반가워</b>", clientId);
        assertThat(first.statusCode()).as(first.body()).isEqualTo(201);
        JsonNode sent = json(first);
        String messageId = sent.path("message").path("id").asText();
        String conversation = sent.path("conversation").path("id").asText();
        assertThat(sent.path("message").path("body").asText()).isEqualTo("안녕\n<b>반가워</b>");
        assertThat(sent.path("message").path("senderId").asText())
                .isEqualTo(luna.id().toString());
        assertThat(sent.path("message").path("conversationId").asText()).isEqualTo(conversation);
        assertThat(sent.path("conversation")
                        .path("counterpart")
                        .path("displayName")
                        .asText())
                .isEqualTo(sol.name());
        assertThat(sent.path("conversation").path("counterpart").path("tag").asText())
                .isEqualTo(sol.tag());
        assertThat(sent.path("conversation").path("counterpart").path("friend").asBoolean())
                .isFalse();
        assertThat(sent.path("conversation")
                        .path("lastMessage")
                        .path("senderIsMe")
                        .asBoolean())
                .isTrue();
        assertThat(sent.path("conversation").path("lastMessage").path("preview").asText())
                .isEqualTo("안녕 <b>반가워</b>");
        assertThat(sent.path("conversation").path("canSend").asBoolean()).isTrue();
        assertThat(sent.path("conversation").get("refusal").isNull()).isTrue();

        // Idempotent: two tabs or a retry with the same clientId get the stored message.
        var again = api.send(luna, sol.id(), "안녕\n<b>반가워</b>", clientId);
        assertThat(again.statusCode()).isEqualTo(201);
        assertThat(json(again).path("message").path("id").asText()).isEqualTo(messageId);
        assertThat(jdbc.queryForObject("select count(*) from loft.message", Integer.class))
                .isEqualTo(1);

        JsonNode list = json(api.conversations(sol));
        assertThat(list.path("unreadConversations").asInt()).isEqualTo(1);
        assertThat(list.get("nextBefore").isNull()).isTrue();
        JsonNode summary = list.path("items").get(0);
        assertThat(summary.path("id").asText()).isEqualTo(conversation);
        assertThat(summary.path("unreadCount").asInt()).isEqualTo(1);
        assertThat(summary.path("lastMessage").path("senderIsMe").asBoolean()).isFalse();
        assertThat(summary.path("counterpart").path("userId").asText())
                .isEqualTo(luna.id().toString());

        JsonNode thread = json(api.thread(sol, conversation));
        assertThat(thread.path("items")).hasSize(1);
        assertThat(thread.get("counterpartReadUpTo").isNull()).isTrue();

        var read = api.read(sol, conversation, messageId);
        assertThat(read.statusCode()).as(read.body()).isEqualTo(200);
        assertThat(json(read).path("unreadConversations").asInt()).isZero();
        assertThat(json(read).path("conversation").path("unreadCount").asInt()).isZero();
        assertThat(json(api.thread(luna, conversation))
                        .path("counterpartReadUpTo")
                        .asText())
                .isEqualTo(messageId);

        JsonNode with = json(api.withUser(luna, sol.id()));
        assertThat(with.path("conversation").path("id").asText()).isEqualTo(conversation);
        Login stranger = user("처음");
        JsonNode none = json(api.withUser(luna, stranger.id()));
        assertThat(none.get("conversation").isNull()).isTrue();
        assertThat(none.path("counterpart").path("displayName").asText()).isEqualTo(stranger.name());
        // Ruling R33: the refusal is known before the first message, on both lookups.
        assertThat(none.path("counterpart").path("canSend").asBoolean()).isTrue();
        assertThat(none.path("counterpart").get("refusal").isNull()).isTrue();
        api.receive(stranger, "FRIENDS");
        JsonNode refused = json(api.withUser(luna, stranger.id())).path("counterpart");
        assertThat(refused.path("canSend").asBoolean()).isFalse();
        assertThat(refused.path("refusal").asText()).isEqualTo("MSG-005");
        JsonNode looked = json(api.recipient(luna, stranger.handle())).path("counterpart");
        assertThat(looked.path("canSend").asBoolean()).isFalse();
        assertThat(looked.path("refusal").asText()).isEqualTo("MSG-005");
        assertThat(with.path("counterpart").path("canSend").asBoolean()).isTrue();

        assertThat(json(http.get("/api/me/message-settings", luna.cookie()))
                        .path("receive")
                        .asText())
                .isEqualTo("EVERYONE");
        assertThat(json(api.receive(luna, "FRIENDS")).path("receive").asText()).isEqualTo("FRIENDS");
        assertThat(json(http.get("/api/me/message-settings", luna.cookie()))
                        .path("receive")
                        .asText())
                .isEqualTo("FRIENDS");
        assertError(api.receive(luna, "ALL"), 400, "MSG-010");

        // One event per committed send (none for the replay) and per read.
        assertThat(committed.events().stream().filter(MessageSent.class::isInstance))
                .singleElement()
                .isEqualTo(new MessageSent(
                        messageId,
                        conversation,
                        luna.id(),
                        sol.id(),
                        "안녕 <b>반가워</b>",
                        Instant.parse(sent.path("message").path("createdAt").asText())));
        assertThat(committed.events().stream().filter(ConversationRead.class::isInstance))
                .singleElement()
                .isEqualTo(new ConversationRead(conversation, sol.id(), luna.id(), messageId, true));
        // CSRF and login are required like every unsafe /api call.
        assertThat(http.send("POST", "/api/me/messages", luna.cookie(), "{}", false)
                        .statusCode())
                .isEqualTo(403);
        assertThat(http.get("/api/me/conversations", null).statusCode()).isEqualTo(401);
    }

    @Test
    void everyRefusalOverRest() {
        Login me = user("보냄");
        Login them = user("받음");
        assertError(api.send(me, them.id(), "  \n "), 400, "MSG-001");
        assertError(api.send(me, them.id(), "가".repeat(501)), 400, "MSG-001");
        assertError(api.send(me, UUID.randomUUID(), "hi"), 404, "MSG-002");
        assertError(api.send(me, me.id(), "hi"), 400, "MSG-003");
        assertError(
                http.send(
                        "POST",
                        "/api/me/messages",
                        me.cookie(),
                        "{\"recipientId\":\"x\",\"body\":\"hi\",\"clientId\":\"" + UUID.randomUUID() + "\"}",
                        true),
                400,
                "MSG-010");

        // I blocked them: MSG-006.
        assertThat(http.send("PUT", "/api/me/blocks/" + them.id(), me.cookie(), null, true)
                        .statusCode())
                .isEqualTo(204);
        assertError(api.send(me, them.id(), "hi"), 403, "MSG-006");
        // They blocked me / they receive from nobody: the same MSG-004, body and all (the block is never revealed).
        var blockedMe = api.send(them, me.id(), "hi");
        assertError(blockedMe, 403, "MSG-004");
        assertThat(http.send("DELETE", "/api/me/blocks/" + them.id(), me.cookie(), null, true)
                        .statusCode())
                .isEqualTo(204);
        api.receive(me, "NOBODY");
        var nobody = api.send(them, me.id(), "hi");
        assertError(nobody, 403, "MSG-004");
        assertThat(json(nobody).get("message")).isEqualTo(json(blockedMe).get("message"));

        api.receive(me, "FRIENDS");
        assertError(api.send(them, me.id(), "hi"), 403, "MSG-005");
        befriend(me.id(), them.id());
        assertThat(api.send(them, me.id(), "hi friend").statusCode()).isEqualTo(201);

        // Daily quota: 20 distinct unanswered non-friend conversations in 24 h, then the 21st person is refused.
        Login sender = user("할당");
        for (int i = 0; i < 20; i++) seedCountingMessage(sender.id());
        assertError(api.send(sender, them.id(), "hi"), 429, "MSG-007");

        // Rate: 10 sends per rolling minute.
        Login fast = user("빠름");
        for (int i = 0; i < 10; i++)
            assertThat(api.send(fast, them.id(), "m" + i).statusCode()).isEqualTo(201);
        var tooFast = api.send(fast, them.id(), "m10");
        assertError(tooFast, 429, "MSG-008");
        assertThat(tooFast.headers().firstValue("Retry-After")).isPresent();
    }

    @Test
    void quotaFlagsAreFixedAtSendTimeOnTheRealSchema() {
        Login a = user("받는A");
        Login stranger = user("낯선");
        api.sent(stranger, a.id(), "처음 보내요"); // A never sent: counts
        api.sent(a, stranger.id(), "답장"); // the stranger had sent: never counts
        api.sent(stranger, a.id(), "또"); // A answered: no longer counts
        assertThat(jdbc.queryForList("select counts_toward_quota from loft.message order by id", Boolean.class))
                .containsExactly(true, false, false);
        Login b = user("친구B");
        Login c = user("친구C");
        befriend(b.id(), c.id());
        api.sent(b, c.id(), "친구야"); // friends at send time: never counts
        jdbc.update("delete from loft.social_friendships");
        api.sent(b, c.id(), "아직 답 없네"); // not friends any more, c never sent: counts
        assertThat(jdbc.queryForList(
                        "select counts_toward_quota from loft.message where sender_id=? order by id",
                        Boolean.class,
                        b.id()))
                .containsExactly(false, true);
    }

    @Test
    void aReusedClientIdForAnotherMessageIs409() {
        Login luna = user("루나");
        Login sol = user("솔라");
        Login eve = user("이브");
        String clientId = UUID.randomUUID().toString();
        assertThat(api.send(luna, sol.id(), "한 번", clientId).statusCode()).isEqualTo(201);
        assertError(api.send(luna, eve.id(), "한 번", clientId), 409, "MSG-010");
        assertError(api.send(luna, sol.id(), "다른", clientId), 409, "MSG-010");
        assertThat(api.send(luna, sol.id(), "한 번", clientId).statusCode()).isEqualTo(201);
    }

    @Test
    void sendRequestsHaveACoarseBudgetWhateverTheOutcome() {
        Login luna = user("예산");
        for (int i = 0; i < 60; i++) assertError(api.send(luna, luna.id(), "hi"), 400, "MSG-003");
        var refused = api.send(luna, luna.id(), "hi");
        assertError(refused, 429, "MSG-008");
        assertThat(refused.headers().firstValue("Retry-After")).isPresent();
    }

    @Test
    void conversationsOfOthersAreNotFound() {
        Login luna = user("루나");
        Login sol = user("솔라");
        Login eve = user("이브");
        JsonNode sent = api.sent(luna, sol.id(), "비밀");
        String conversation = sent.path("conversation").path("id").asText();
        String messageId = sent.path("message").path("id").asText();
        assertError(api.thread(eve, conversation), 404, "MSG-009");
        assertError(api.read(eve, conversation, messageId), 404, "MSG-009");
        assertError(api.thread(eve, UUID.randomUUID().toString()), 404, "MSG-009");
        assertError(api.thread(eve, "nope"), 404, "MSG-009");
        assertThat(json(api.conversations(eve)).path("items")).isEmpty();
        assertThat(json(api.withUser(eve, luna.id())).get("conversation").isNull())
                .isTrue();
        assertError(http.get("/api/me/conversations?before=" + messageId, luna.cookie()), 400, "MSG-010");
        assertError(http.get("/api/me/conversations?limit=51", luna.cookie()), 400, "MSG-010");
    }

    @Test
    void messageLookupsHideNicknameOnlyAccounts() {
        Login sender = user("보내는사람");
        String pending = http.devLogin("pending-message@example.com", "아직온보딩", false);
        JsonNode me = json(http.get("/api/me", pending));
        UUID id = UUID.fromString(me.path("id").asText());
        String handle =
                me.at("/nickname/name").asText() + "#" + me.at("/nickname/tag").asText();

        assertError(api.recipient(sender, handle), 404, "MSG-002");
        assertError(api.withUser(sender, id), 404, "MSG-002");
        assertError(api.send(sender, id, "hi"), 404, "MSG-002");
    }

    @Test
    void malformedHandlesKeepMessageErrorCodeAndMessage() {
        Login sender = user("잘못된요청");
        for (String handle : List.of("bad", "name#123", "name#abcd", "name#1234#5678", "admin#1234")) {
            var response = api.recipient(sender, handle);
            assertError(response, 400, "MSG-010");
            assertThat(json(response).path("message").asText()).isEqualTo("쪽지 요청이 올바르지 않아요");
        }
        // Sending selects recipientId, never a handle; handle-shaped IDs retain MSG-010.
        var send = http.send(
                "POST",
                "/api/me/messages",
                sender.cookie(),
                "{\"recipientId\":\"name#123\",\"body\":\"hi\",\"clientId\":\"" + UUID.randomUUID() + "\"}",
                true);
        assertError(send, 400, "MSG-010");
        assertThat(json(send).path("message").asText()).isEqualTo("쪽지 요청이 올바르지 않아요");
    }

    @Test
    void recipientLookupIsExactOnly() {
        Login luna = user("루나");
        Login sol = user("솔라찾기");
        assertThat(json(api.recipient(luna, sol.handle()))
                        .path("counterpart")
                        .path("userId")
                        .asText())
                .isEqualTo(sol.id().toString());
        assertError(api.recipient(luna, sol.name().substring(0, 2) + "#" + sol.tag()), 404, "MSG-002");
        assertError(
                api.recipient(luna, sol.name() + "#" + (sol.tag().equals("0000") ? "0001" : "0000")), 404, "MSG-002");
        assertError(api.recipient(luna, sol.name()), 400, "MSG-010");
        assertError(api.recipient(luna, luna.handle()), 400, "MSG-003");
        assertError(http.get("/api/messages/recipients", luna.cookie()), 400, "MSG-010");
    }

    @Test
    void concurrentFirstSendsBetweenOnePairMakeOneConversation() throws Exception {
        var pool = Executors.newFixedThreadPool(2);
        try {
            for (int round = 0; round < 5; round++) {
                Login a = user("동시A");
                Login b = user("동시B");
                var start = new CyclicBarrier(2);
                Future<Integer> ab = pool.submit(() -> {
                    start.await();
                    return api.send(a, b.id(), "a→b").statusCode();
                });
                Future<Integer> ba = pool.submit(() -> {
                    start.await();
                    return api.send(b, a.id(), "b→a").statusCode();
                });
                assertThat(ab.get(10, TimeUnit.SECONDS)).isEqualTo(201);
                assertThat(ba.get(10, TimeUnit.SECONDS)).isEqualTo(201);
                assertThat(jdbc.queryForObject(
                                "select count(*) from loft.conversation where ? in (user_low,user_high)",
                                Integer.class,
                                a.id()))
                        .isEqualTo(1);
                assertThat(jdbc.queryForList(
                                "select p.unread_count from loft.conversation_participant p join loft.conversation c on c.id=p.conversation_id where ? in (c.user_low,c.user_high)",
                                Integer.class,
                                a.id()))
                        .containsExactly(1, 1);
            }
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void purgeRemovesMessagesOlderThan90DaysAndConversationsLeftEmpty() {
        Login luna = user("루나");
        Login sol = user("솔라");
        Login old = user("옛날");
        JsonNode oldOne = api.sent(sol, luna.id(), "오래된");
        api.sent(sol, luna.id(), "새것");
        JsonNode gone = api.sent(old, luna.id(), "다 오래된");
        Timestamp ninetyOneDays = Timestamp.from(clock.instant().minus(Duration.ofDays(91)));
        jdbc.update(
                "update loft.message set created_at=? where id=?",
                ninetyOneDays,
                oldOne.path("message").path("id").asText());
        jdbc.update(
                "update loft.message set created_at=? where conversation_id=?",
                ninetyOneDays,
                gone.path("conversation").path("id").asText());
        jdbc.update(
                "update loft.conversation set last_message_at=? where id=?",
                ninetyOneDays,
                gone.path("conversation").path("id").asText());
        // Reads already hide them before the purge.
        assertThat(json(api.thread(luna, oldOne.path("conversation").path("id").asText()))
                        .path("items"))
                .hasSize(1);
        assertThat(json(api.conversations(luna)).path("items")).hasSize(1);

        var result = retention.purge();

        assertThat(result.messages()).isEqualTo(2);
        assertThat(result.conversations()).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from loft.message", Integer.class))
                .isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from loft.conversation", Integer.class))
                .isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from loft.conversation_participant", Integer.class))
                .isEqualTo(2);
        // The unread count no longer includes the purged message.
        assertThat(json(api.conversations(luna))
                        .path("items")
                        .get(0)
                        .path("unreadCount")
                        .asInt())
                .isEqualTo(1);
    }

    @Test
    void accountDeletionLeavesTheCounterpartATombstoneWithoutMessages() {
        Login luna = user("루나");
        Login sol = user("솔라");
        JsonNode sent = api.sent(luna, sol.id(), "안녕");
        api.sent(sol, luna.id(), "응");
        api.receive(sol, "FRIENDS");
        String conversation = sent.path("conversation").path("id").asText();

        assertThat(http.send("DELETE", "/api/me", sol.cookie(), null, true).statusCode())
                .isEqualTo(204);

        JsonNode item = json(api.conversations(luna)).path("items").get(0);
        assertThat(item.path("id").asText()).isEqualTo(conversation);
        assertThat(item.path("counterpart").path("deleted").asBoolean()).isTrue();
        assertThat(item.path("counterpart").get("displayName").isNull()).isTrue();
        assertThat(item.get("lastMessage").isNull()).isTrue();
        assertThat(item.path("unreadCount").asInt()).isZero();
        assertThat(item.path("canSend").asBoolean()).isFalse();
        assertThat(item.path("refusal").asText()).isEqualTo("MSG-002");
        assertThat(json(api.thread(luna, conversation)).path("items")).isEmpty();
        assertThat(json(api.withUser(luna, sol.id()))
                        .path("conversation")
                        .path("id")
                        .asText())
                .isEqualTo(conversation);
        assertError(api.send(luna, sol.id(), "아직 있어?"), 404, "MSG-002");
        assertThat(jdbc.queryForObject("select count(*) from loft.message", Integer.class))
                .isZero();
        assertThat(jdbc.queryForObject(
                        "select count(*) from loft.conversation_participant where user_id=?", Integer.class, sol.id()))
                .isZero();
        assertThat(jdbc.queryForObject(
                        "select count(*) from loft.message_setting where user_id=?", Integer.class, sol.id()))
                .isZero();
        // The 90-day purge removes the tombstone, keyed on the last message time.
        jdbc.update(
                "update loft.conversation set last_message_at=? where id=?",
                Timestamp.from(clock.instant().minus(Duration.ofDays(91))),
                conversation);
        retention.purge();
        assertThat(jdbc.queryForObject("select count(*) from loft.conversation", Integer.class))
                .isZero();
    }

    private void befriend(UUID a, UUID b) {
        jdbc.update(
                "insert into loft.social_friendships(user_low,user_high,created_at) values (least(?::uuid,?::uuid),greatest(?::uuid,?::uuid),now())",
                a,
                b,
                a,
                b);
    }

    private void seedCountingMessage(UUID sender) {
        UUID other = UUID.randomUUID();
        String low = sender.toString().compareTo(other.toString()) < 0 ? sender.toString() : other.toString();
        String high = low.equals(sender.toString()) ? other.toString() : sender.toString();
        String conversation = UUID.randomUUID().toString();
        Timestamp now = Timestamp.from(clock.instant());
        jdbc.update(
                "insert into loft.conversation(id,user_low,user_high,initiator_id,created_at,last_message_at) values (?,?::uuid,?::uuid,?,?,?)",
                conversation,
                low,
                high,
                sender,
                now,
                now);
        jdbc.update(
                "insert into loft.message(id,conversation_id,sender_id,body,counts_toward_quota,created_at) values (?,?,?,'hi',true,?)",
                UUID.randomUUID().toString(),
                conversation,
                sender,
                now);
    }
}
