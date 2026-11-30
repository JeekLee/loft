package com.jeeklee.loft.api.realtime;

import static org.assertj.core.api.Assertions.*;
import static org.awaitility.Awaitility.await;

import com.fasterxml.jackson.databind.JsonNode;
import com.jeeklee.loft.notification.application.service.MessageNotifications;
import com.jeeklee.loft.protocol.v1.NotificationItem;
import com.jeeklee.loft.protocol.v1.NotificationKind;
import com.jeeklee.loft.protocol.v1.ServerMessage;
import com.jeeklee.loft.social.MessageItSupport;
import com.jeeklee.loft.social.MessageItSupport.Login;
import com.jeeklee.loft.social.application.service.MessageService;
import com.jeeklee.loft.social.domain.model.common.UserId;
import com.jeeklee.loft.support.*;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * M22 N (ruling R15): messages become MESSAGE_RECEIVED inbox items. Unread messages from one sender collapse into one
 * item; opening the inbox or reading the conversation to the latest message marks it read; one push per committed
 * send; a rollback leaves nothing. Same context as {@code MessageRealtimeIT} (KI-008).
 */
@IntegrationTest
@org.junit.jupiter.api.extension.ExtendWith(com.jeeklee.loft.support.NotificationOutboxTestDelivery.class)
@ActiveProfiles("e2e")
class MessageNotificationIT {
    @LocalServerPort
    int port;

    @Autowired
    MessageService messages;

    @Autowired
    MessageNotifications notifications;

    @Autowired
    PlatformTransactionManager manager;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    com.jeeklee.loft.social.application.service.MessageAccountDeletion messageDeletion;

    LoftHttp http;
    MessageItSupport api;
    final List<StudioTestClient> tabs = new ArrayList<>();
    final ExecutorService pool = Executors.newFixedThreadPool(2);

    @BeforeEach
    void setUp() {
        http = new LoftHttp(port);
        api = new MessageItSupport(http);
    }

    @AfterEach
    void tearDown() throws Exception {
        pool.shutdownNow();
        for (var tab : tabs) tab.close();
    }

    Login user(String name) {
        return api.login("msg-ntf-" + UUID.randomUUID() + "@example.com", name);
    }

    StudioTestClient tab(Login user) throws Exception {
        var tab = StudioTestClient.connect(port, user.cookie());
        tabs.add(tab);
        return tab;
    }

    JsonNode sent(Login from, UUID to, String text) {
        var result = api.sent(from, to, text);
        NotificationOutboxTestDelivery.awaitSettled(jdbc);
        return result;
    }

    JsonNode inbox(Login user) {
        NotificationOutboxTestDelivery.awaitSettled(jdbc);
        var response = http.get("/api/me/notifications", user.cookie());
        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        return MessageItSupport.json(response);
    }

    List<JsonNode> messageItems(Login user) {
        List<JsonNode> found = new ArrayList<>();
        inbox(user).path("items").forEach(item -> {
            if (item.path("kind").asText().equals("MESSAGE_RECEIVED")) found.add(item);
        });
        return found;
    }

    NotificationItem nextItem(StudioTestClient tab) throws Exception {
        var changed = tab.next(ServerMessage::hasNotificationsChanged);
        assertThat(changed.getSeq()).isZero();
        return changed.getNotificationsChanged().getUpsertedList().stream()
                .filter(i -> i.getKind() == NotificationKind.NOTIFICATION_KIND_MESSAGE_RECEIVED)
                .findFirst()
                .orElseThrow();
    }

    int rows(UUID recipient) {
        NotificationOutboxTestDelivery.awaitSettled(jdbc);
        return jdbc.queryForObject(
                "select count(*) from loft.notification where recipient_id=? and kind='MESSAGE_RECEIVED'",
                Integer.class,
                recipient);
    }

    @Test
    void threeMessagesFromOneSenderAreOneUnreadItemWithTheLatestPreviewAndOnePushEach() throws Exception {
        Login luna = user("묶음루나");
        Login sol = user("묶음솔라");
        var solTab = tab(sol);
        var lunaTab = tab(luna);
        String conversation = null;
        String itemId = null;
        for (int i = 1; i <= 3; i++) {
            var sent = sent(luna, sol.id(), "쪽지 " + i + "\n둘째 줄");
            conversation = sent.path("conversation").path("id").asText();
            var pushed = nextItem(solTab);
            if (itemId == null) itemId = pushed.getId();
            assertThat(pushed.getId()).as("always the same item").isEqualTo(itemId);
            assertThat(pushed.getRead()).isFalse();
            assertThat(pushed.getActor().getUserId()).isEqualTo(luna.id().toString());
            assertThat(pushed.getMessage().getConversationId()).isEqualTo(conversation);
            assertThat(pushed.getMessage().getCount()).isEqualTo(i);
            assertThat(pushed.getMessage().getPreview()).isEqualTo("쪽지 " + i + " 둘째 줄");
        }
        lunaTab.assertNothing(ServerMessage::hasNotificationsChanged, 150);
        solTab.assertNothing(ServerMessage::hasNotificationsChanged, 100);

        var page = inbox(sol);
        assertThat(page.path("unreadCount").asInt()).isEqualTo(1);
        var item = page.path("items").get(0);
        assertThat(page.path("items")).hasSize(1);
        assertThat(item.path("id").asText()).isEqualTo(itemId);
        assertThat(item.path("kind").asText()).isEqualTo("MESSAGE_RECEIVED");
        assertThat(item.path("read").asBoolean()).isFalse();
        assertThat(item.path("actor").path("userId").asText())
                .isEqualTo(luna.id().toString());
        assertThat(item.path("actor").path("displayName").asText()).isEqualTo(luna.name());
        assertThat(item.path("message").path("conversationId").asText()).isEqualTo(conversation);
        assertThat(item.path("message").path("count").asInt()).isEqualTo(3);
        assertThat(item.path("message").path("preview").asText()).isEqualTo("쪽지 3 둘째 줄");
        assertThat(item.path("message").size())
                .as("REST exposes only these three")
                .isEqualTo(3);
        for (String other : List.of("studio", "friendRequest", "perform"))
            assertThat(item.get(other).isNull()).as(other).isTrue();
        // created_at follows the latest message: the item's age is the newest message's.
        var latest = MessageItSupport.json(api.thread(sol, conversation))
                .path("items")
                .get(0)
                .path("createdAt")
                .asText();
        assertThat(Instant.parse(item.path("createdAt").asText())).isEqualTo(Instant.parse(latest));
        assertThat(messageItems(luna)).as("the sender gets nothing").isEmpty();
    }

    @Test
    void openingTheInboxMarksTheItemReadSoTheNextMessageStartsANewRow() throws Exception {
        Login luna = user("새줄루나");
        Login sol = user("새줄솔라");
        sent(luna, sol.id(), "첫 쪽지");
        sent(luna, sol.id(), "둘째 쪽지");
        String first = messageItems(sol).getFirst().path("id").asText();
        var read = http.send("POST", "/api/me/notifications/read", sol.cookie(), "{\"ids\":[\"" + first + "\"]}", true);
        assertThat(read.statusCode()).as(read.body()).isEqualTo(200);

        var solTab = tab(sol);
        sent(luna, sol.id(), "셋째 쪽지");
        var pushed = nextItem(solTab);
        assertThat(pushed.getId()).isNotEqualTo(first);
        assertThat(pushed.getMessage().getCount()).isEqualTo(1);

        var items = messageItems(sol);
        assertThat(items).hasSize(2);
        assertThat(items.get(0).path("id").asText()).isEqualTo(pushed.getId());
        assertThat(items.get(0).path("read").asBoolean()).isFalse();
        assertThat(items.get(0).path("message").path("preview").asText()).isEqualTo("셋째 쪽지");
        assertThat(items.get(1).path("id").asText()).isEqualTo(first);
        assertThat(items.get(1).path("read").asBoolean()).isTrue();
        assertThat(items.get(1).path("message").path("count").asInt()).isEqualTo(2);
    }

    @Test
    void readingTheConversationToTheLatestMessageMarksTheItemReadAndPushes() throws Exception {
        Login luna = user("읽음루나");
        Login sol = user("읽음솔라");
        var one = sent(luna, sol.id(), "하나");
        sent(luna, sol.id(), "둘");
        String conversation = one.path("conversation").path("id").asText();
        String firstMessage = one.path("message").path("id").asText();
        String itemId = messageItems(sol).getFirst().path("id").asText();
        var solTab = tab(sol);

        // Up to an older message: something from luna is still unread, so the item stays unread and nothing is pushed.
        assertThat(api.read(sol, conversation, firstMessage).statusCode()).isEqualTo(200);
        solTab.assertNothing(ServerMessage::hasNotificationsChanged, 150);
        assertThat(messageItems(sol).getFirst().path("read").asBoolean()).isFalse();

        String latest = MessageItSupport.json(api.thread(sol, conversation))
                .path("items")
                .get(0)
                .path("id")
                .asText();
        assertThat(api.read(sol, conversation, latest).statusCode()).isEqualTo(200);
        var changed = solTab.next(ServerMessage::hasNotificationsChanged).getNotificationsChanged();
        assertThat(changed.getUnreadCount()).isZero();
        assertThat(changed.getUpsertedList()).singleElement().satisfies(item -> {
            assertThat(item.getId()).isEqualTo(itemId);
            assertThat(item.getRead()).isTrue();
        });
        assertThat(inbox(sol).path("unreadCount").asInt()).isZero();

        // Reading again changes nothing and pushes nothing.
        assertThat(api.read(sol, conversation, latest).statusCode()).isEqualTo(200);
        solTab.assertNothing(ServerMessage::hasNotificationsChanged, 150);
    }

    @Test
    void concurrentSendsFromTheSameSenderEndWithOneUnreadRowCountingBoth() throws Exception {
        Login luna = user("동시루나");
        Login sol = user("동시솔라");
        var conversation =
                sent(luna, sol.id(), "시작").path("conversation").path("id").asText();
        String read = messageItems(sol).getFirst().path("id").asText();
        http.send("POST", "/api/me/notifications/read", sol.cookie(), "{\"ids\":[\"" + read + "\"]}", true);
        // The message BC serialises one pair's sends (its advisory lock), so race the notification layer directly:
        // the first transaction inserts the item and stays open; the second finds no committed item, so its insert
        // waits on the first one's unique index entry, loses, and must collapse into the item the first committed.
        var ready = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        Future<?> first = pool.submit(() -> new TransactionTemplate(manager).executeWithoutResult(s -> {
            notifications.received(
                    sol.id(), luna.id(), conversation, "0190a000-0000-7000-8000-00000000f001", "앞", Instant.now());
            ready.countDown();
            try {
                assertThat(release.await(30, TimeUnit.SECONDS)).isTrue();
            } catch (InterruptedException e) {
                throw new IllegalStateException(e);
            }
        }));
        assertThat(ready.await(20, TimeUnit.SECONDS)).isTrue();
        Future<?> second = pool.submit(() -> new TransactionTemplate(manager)
                .executeWithoutResult(s -> notifications.received(
                        sol.id(),
                        luna.id(),
                        conversation,
                        "0190a000-0000-7000-8000-00000000f002",
                        "뒤",
                        Instant.now())));
        await().atMost(Duration.ofSeconds(20))
                .until(() -> jdbc.queryForObject(
                                "select count(*) from pg_stat_activity where datname=current_database() and wait_event_type='Lock' and wait_event='transactionid' and query like ?",
                                Integer.class,
                                "%insert into loft.notification%")
                        > 0);
        release.countDown();
        first.get(20, TimeUnit.SECONDS);
        second.get(20, TimeUnit.SECONDS);

        var unread = messageItems(sol).stream()
                .filter(i -> !i.path("read").asBoolean())
                .toList();
        assertThat(unread).singleElement().satisfies(item -> {
            assertThat(item.path("message").path("count").asInt()).isEqualTo(2);
            assertThat(item.path("message").path("preview").asText()).isEqualTo("뒤");
        });

        // End-to-end sanity check, not race coverage: two REST sends at once are serialised by the message BC's
        // advisory locks before they reach the inbox, and still leave one unread row.
        var a = pool.submit(() -> sent(luna, sol.id(), "동시 하나"));
        var b = pool.submit(() -> sent(luna, sol.id(), "동시 둘"));
        a.get(20, TimeUnit.SECONDS);
        b.get(20, TimeUnit.SECONDS);
        assertThat(messageItems(sol).stream().filter(i -> !i.path("read").asBoolean()))
                .singleElement()
                .satisfies(item ->
                        assertThat(item.path("message").path("count").asInt()).isEqualTo(4));
    }

    @Test
    void aRolledBackSendLeavesNoItemAndNoPush() throws Exception {
        Login luna = user("취소루나");
        Login sol = user("취소솔라");
        var solTab = tab(sol);
        new TransactionTemplate(manager).executeWithoutResult(s -> {
            messages.send(
                    new UserId(luna.id()),
                    sol.id().toString(),
                    "취소",
                    UUID.randomUUID().toString());
            s.setRollbackOnly();
        });
        solTab.assertNothing(ServerMessage::hasNotificationsChanged, 150);
        assertThat(rows(sol.id())).isZero();
        assertThat(inbox(sol).path("unreadCount").asInt()).isZero();
    }

    @Test
    void aDeletedSendersItemStaysNeutralAndLosesItsPreview() throws Exception {
        Login luna = user("떠난루나");
        Login sol = user("남은솔라");
        Login eve = user("남은이브");
        sent(luna, sol.id(), "잘 있어");
        sent(luna, sol.id(), "정말로");
        sent(eve, sol.id(), "나는 남아");
        sent(sol, luna.id(), "솔라가 루나에게");
        var solTab = tab(sol);
        assertThat(http.send("DELETE", "/api/me", luna.cookie(), null, true).statusCode())
                .isEqualTo(204);

        // Ruling R30: the counterpart keeps no copy of the deleted user's messages (R13), so the preview is blanked;
        // the row, its count and its unread state stay, and the actor renders neutral (no name).
        var pushed = nextItem(solTab);
        assertThat(pushed.getActor().getUserId()).isEqualTo(luna.id().toString());
        assertThat(pushed.getActor().hasDisplayName()).isFalse();
        assertThat(pushed.getMessage().getPreview()).isEmpty();
        assertThat(pushed.getMessage().getCount()).isEqualTo(2);
        var items = messageItems(sol);
        assertThat(items).hasSize(2);
        var lunas = items.stream()
                .filter(i ->
                        i.path("actor").path("userId").asText().equals(luna.id().toString()))
                .findFirst()
                .orElseThrow();
        assertThat(lunas.path("actor").get("displayName").isNull()).isTrue();
        assertThat(lunas.path("actor").get("tag").isNull()).isTrue();
        assertThat(lunas.path("read").asBoolean()).isFalse();
        assertThat(lunas.path("message").path("count").asInt()).isEqualTo(2);
        assertThat(lunas.path("message").path("preview").asText()).isEmpty();
        var eves = items.stream()
                .filter(i ->
                        i.path("actor").path("userId").asText().equals(eve.id().toString()))
                .findFirst()
                .orElseThrow();
        assertThat(eves.path("message").path("preview").asText())
                .as("other senders untouched")
                .isEqualTo("나는 남아");
        assertThat(rows(luna.id()))
                .as("the deleted user's own inbox is gone (M20)")
                .isZero();
        assertThat(jdbc.queryForObject(
                        "select count(*) from loft.notification where actor_id=? and payload->>'preview'<>''",
                        Integer.class,
                        luna.id()))
                .isZero();
    }

    @Test
    void aSendInFlightDuringTheMessageForgetEndsWithABlankPreview() throws Exception {
        // Ruling R32: the deleting user's send passed its checks and holds the message locks; its item (a new row, not
        // a collapse) is written only at its commit. The message BC's forget waits for that lock, then deletes the
        // messages and blanks the previews in its own transaction — so the late item cannot keep a copy (R13). The
        // forget is called directly so the identity-event fallback (NotificationAccountDeletion) plays no part.
        Login luna = user("지우는루나");
        Login sol = user("받는솔라");
        var ready = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        Future<?> send = pool.submit(() -> new TransactionTemplate(manager).executeWithoutResult(s -> {
            messages.send(
                    new UserId(luna.id()),
                    sol.id().toString(),
                    "지워질 쪽지",
                    UUID.randomUUID().toString());
            ready.countDown();
            try {
                assertThat(release.await(30, TimeUnit.SECONDS)).isTrue();
            } catch (InterruptedException e) {
                throw new IllegalStateException(e);
            }
        }));
        assertThat(ready.await(20, TimeUnit.SECONDS)).isTrue();
        assertThat(rows(sol.id()))
                .as("the item is written at the send's commit")
                .isZero();
        var solTab = tab(sol);
        Future<?> forget = pool.submit(() -> messageDeletion.delete(new UserId(luna.id())));
        await().atMost(Duration.ofSeconds(20))
                .until(() -> jdbc.queryForObject(
                                "select count(*) from pg_stat_activity where datname=current_database() and wait_event_type='Lock' and wait_event='advisory' and query like ?",
                                Integer.class,
                                "%pg_advisory_xact_lock%")
                        > 0);
        release.countDown();
        send.get(20, TimeUnit.SECONDS);
        forget.get(20, TimeUnit.SECONDS);
        NotificationOutboxTestDelivery.awaitSettled(jdbc);

        assertThat(jdbc.queryForObject("select count(*) from loft.message", Integer.class))
                .isZero();
        var item = messageItems(sol).getFirst();
        assertThat(item.path("message").path("count").asInt()).isEqualTo(1);
        assertThat(item.path("message").path("preview").asText()).isEmpty();
        // Pushes read the committed row after each commit (in order per recipient), so the send's push may already be
        // blank; either way a blank one arrives and nothing after it brings the preview back.
        java.util.function.Predicate<ServerMessage> withPreview = m -> m.hasNotificationsChanged()
                && m.getNotificationsChanged().getUpsertedList().stream()
                        .anyMatch(i ->
                                i.hasMessage() && !i.getMessage().getPreview().isEmpty());
        solTab.next(m -> m.hasNotificationsChanged()
                && m.getNotificationsChanged().getUpsertedList().stream()
                        .anyMatch(i ->
                                i.hasMessage() && i.getMessage().getPreview().isEmpty()));
        solTab.assertNothing(withPreview, 150);
    }

    @Test
    void aSendToTheDeletingUserInFlightDuringTheMessageForgetLeavesNothingInTheirInbox() throws Exception {
        // The mirror window (M20 R10: a deleted user's inbox is deleted): a send *to* the deleting user passed its
        // checks and holds both users' message locks; its item for the deleting user is written at its commit, after
        // the identity-event inbox delete may already have run. The forget, under the same locks, deletes it.
        Login sol = user("보내는솔라");
        Login luna = user("떠나는루나");
        var ready = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        Future<?> send = pool.submit(() -> new TransactionTemplate(manager).executeWithoutResult(s -> {
            messages.send(
                    new UserId(sol.id()),
                    luna.id().toString(),
                    "늦은 쪽지",
                    UUID.randomUUID().toString());
            ready.countDown();
            try {
                assertThat(release.await(30, TimeUnit.SECONDS)).isTrue();
            } catch (InterruptedException e) {
                throw new IllegalStateException(e);
            }
        }));
        assertThat(ready.await(20, TimeUnit.SECONDS)).isTrue();
        Future<?> forget = pool.submit(() -> messageDeletion.delete(new UserId(luna.id())));
        await().atMost(Duration.ofSeconds(20))
                .until(() -> jdbc.queryForObject(
                                "select count(*) from pg_stat_activity where datname=current_database() and wait_event_type='Lock' and wait_event='advisory' and query like ?",
                                Integer.class,
                                "%pg_advisory_xact_lock%")
                        > 0);
        release.countDown();
        send.get(20, TimeUnit.SECONDS);
        forget.get(20, TimeUnit.SECONDS);
        NotificationOutboxTestDelivery.awaitSettled(jdbc);

        assertThat(jdbc.queryForObject(
                        "select count(*) from loft.notification where recipient_id=?", Integer.class, luna.id()))
                .isZero();
    }
}
