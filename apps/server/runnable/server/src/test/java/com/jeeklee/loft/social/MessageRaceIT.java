package com.jeeklee.loft.social;

import static com.jeeklee.loft.social.MessageItSupport.json;
import static org.assertj.core.api.Assertions.*;
import static org.awaitility.Awaitility.await;

import com.jeeklee.loft.identity.application.service.AccountService;
import com.jeeklee.loft.shared.exception.AbstractException;
import com.jeeklee.loft.shared.exception.CommonErrorCode;
import com.jeeklee.loft.social.MessageItSupport.Login;
import com.jeeklee.loft.social.application.repository.ConversationRepository;
import com.jeeklee.loft.social.application.service.*;
import com.jeeklee.loft.social.domain.model.common.UserId;
import com.jeeklee.loft.social.domain.model.conversation.ConversationId;
import com.jeeklee.loft.social.domain.model.conversation.ConversationPair;
import com.jeeklee.loft.social.domain.model.message.Message;
import com.jeeklee.loft.social.domain.model.message.MessageBody;
import com.jeeklee.loft.social.domain.model.message.MessageId;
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
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Interleavings on the real database, made deterministic with latches and by waiting until PostgreSQL reports the
 * other transaction blocked on a lock (observable readiness, no sleeps): account deletion vs. in-flight sends (I1),
 * appends behind a read cursor (M4), appends into a quiet conversation while the purge runs (M5).
 */
@IntegrationTest
@org.junit.jupiter.api.extension.ExtendWith(com.jeeklee.loft.support.NotificationOutboxTestDelivery.class)
@ActiveProfiles("e2e")
class MessageRaceIT {
    @LocalServerPort
    int port;

    @Autowired
    MessageService messages;

    @Autowired
    AccountService accounts;

    @Autowired
    ConversationRepository conversations;

    @Autowired
    MessageAccountDeletion accountDeletion;

    @Autowired
    MessageRetention retention;

    @Autowired
    PlatformTransactionManager manager;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    Clock clock;

    MessageItSupport api;
    final ExecutorService pool = Executors.newFixedThreadPool(2);

    @BeforeEach
    void setUp() {
        api = new MessageItSupport(new LoftHttp(port));
    }

    @AfterEach
    void tearDown() {
        pool.shutdownNow();
    }

    private Login user(String name) {
        return api.login("race-" + UUID.randomUUID() + "@example.com", name);
    }

    /** Runs {@code body} in a transaction that stays open (locks held) until {@code release} opens. */
    private Future<?> holdOpen(Runnable body, CountDownLatch ready, CountDownLatch release) {
        return pool.submit(() -> new TransactionTemplate(manager).executeWithoutResult(s -> {
            body.run();
            ready.countDown();
            try {
                assertThat(release.await(30, TimeUnit.SECONDS)).isTrue();
            } catch (InterruptedException e) {
                throw new IllegalStateException(e);
            }
        }));
    }

    /**
     * Waits until a backend of this test database is blocked on a {@code waitEvent} lock while running a statement
     * that contains {@code statement} (so a stray waiter of another context or statement cannot release a latch early).
     */
    private void awaitBlockedOnLock(String waitEvent, String statement) {
        await().atMost(Duration.ofSeconds(20))
                .until(() -> jdbc.queryForObject(
                                "select count(*) from pg_stat_activity where datname=current_database() and wait_event_type='Lock' and wait_event=? and query like ?",
                                Integer.class,
                                waitEvent,
                                "%" + statement + "%")
                        > 0);
    }

    private void deleteAccountWhileASendIsInFlight(Login sender, Login recipient, Login deleted) throws Exception {
        var ready = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        Future<?> send = holdOpen(
                () -> messages.send(
                        new UserId(sender.id()),
                        recipient.id().toString(),
                        "마지막 쪽지",
                        UUID.randomUUID().toString()),
                ready,
                release);
        assertThat(ready.await(20, TimeUnit.SECONDS)).isTrue();
        Future<?> deletion = pool.submit(() -> accounts.delete(new com.jeeklee.loft.identity.domain.model.user.UserId(
                deleted.id().toString())));
        // The identity delete commits; its cleanup (forget) then waits for the in-flight send's lock.
        awaitBlockedOnLock("advisory", "pg_advisory_xact_lock");
        assertThat(deletion.isDone()).isFalse();
        release.countDown();
        send.get(20, TimeUnit.SECONDS);
        deletion.get(20, TimeUnit.SECONDS);
    }

    @Test
    void aSendByTheDeletedUserCommittedDuringDeletionLeavesNothingBehind() throws Exception {
        Login luna = user("남는루나");
        Login gone = user("떠나는이");
        api.sent(luna, gone.id(), "안녕");

        deleteAccountWhileASendIsInFlight(gone, luna, gone);

        assertThat(jdbc.queryForObject("select count(*) from loft.message", Integer.class))
                .isZero();
        assertThat(jdbc.queryForObject(
                        "select count(*) from loft.conversation_participant where user_id=?", Integer.class, gone.id()))
                .isZero();
        var item = json(api.conversations(luna)).path("items").get(0);
        assertThat(item.path("counterpart").path("deleted").asBoolean()).isTrue();
        assertThat(item.get("lastMessage").isNull()).isTrue();
        assertThat(item.path("unreadCount").asInt()).isZero();
        // A later request of the deleted user (a session not closed yet) cannot write again.
        assertThatThrownBy(() -> messages.send(
                        new UserId(gone.id()),
                        luna.id().toString(),
                        "또",
                        UUID.randomUUID().toString()))
                .isInstanceOf(AbstractException.class)
                .extracting(e -> ((AbstractException) e).errorCode())
                .isEqualTo(CommonErrorCode.UNAUTHENTICATED);
        assertThat(jdbc.queryForObject("select count(*) from loft.message", Integer.class))
                .isZero();
    }

    @Test
    void aFirstSendToTheDeletedUserCommittedDuringDeletionLeavesNoOrphanRow() throws Exception {
        Login luna = user("보내는루나");
        Login gone = user("떠나는솔");

        deleteAccountWhileASendIsInFlight(luna, gone, gone);

        assertThat(jdbc.queryForObject("select count(*) from loft.message", Integer.class))
                .isZero();
        assertThat(jdbc.queryForObject(
                        "select count(*) from loft.conversation_participant where user_id=?", Integer.class, gone.id()))
                .isZero();
        var item = json(api.conversations(luna)).path("items").get(0);
        assertThat(item.path("counterpart").path("deleted").asBoolean()).isTrue();
        assertThat(item.get("lastMessage").isNull()).isTrue();
        MessageItSupport.assertError(api.send(luna, gone.id(), "있어?"), 404, "MSG-002");
    }

    /**
     * N1: the purge holds a deleted old message and next locks the conversation's participant rows (the two steps of
     * {@code purgeMessages}, run here with a pause between them); the account cleanup runs in between. Under the one
     * lock order (conversation → message → participant) the cleanup waits on the message while holding no participant
     * row, so both commit; in the old order (participants first) they deadlocked. The cleanup runs without the listener's
     * retry, so a regression of the order fails here.
     */
    @Test
    void accountDeletionAndThePurgeOfTheSameConversationBothCommit() throws Exception {
        Login luna = user("정리루나");
        Login gone = user("정리떠남");
        var old = api.sent(gone, luna.id(), "오래된 말");
        api.sent(gone, luna.id(), "최근 말");
        String conversation = old.path("conversation").path("id").asText();
        String oldId = old.path("message").path("id").asText();
        jdbc.update(
                "update loft.message set created_at=? where id=?",
                Timestamp.from(clock.instant().minus(Duration.ofDays(91))),
                oldId);

        var deleted = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        Future<?> purge = pool.submit(() -> new TransactionTemplate(manager).executeWithoutResult(s -> {
            // purgeMessages, step 1: the old message rows are deleted (and locked) ...
            assertThat(jdbc.update("delete from loft.message where id=?", oldId))
                    .isOne();
            deleted.countDown();
            try {
                assertThat(release.await(30, TimeUnit.SECONDS)).isTrue();
            } catch (InterruptedException e) {
                throw new IllegalStateException(e);
            }
            // ... step 2: the recount locks the participant rows in (conversation, user) order.
            jdbc.queryForList(
                    "select 1 from loft.conversation_participant where conversation_id in (?) order by conversation_id,user_id for update",
                    conversation);
        }));
        assertThat(deleted.await(20, TimeUnit.SECONDS)).isTrue();
        // The cleanup itself, without the event listener's retry: a deadlock (a lock-order regression) fails this test
        // instead of being retried away.
        Future<?> deletion = pool.submit(() -> accountDeletion.delete(new UserId(gone.id())));
        // The cleanup reaches the conversation's messages and waits for the purge's deleted row.
        awaitBlockedOnLock("transactionid", "delete from loft.message where conversation_id in");
        release.countDown();
        purge.get(20, TimeUnit.SECONDS);
        deletion.get(20, TimeUnit.SECONDS);

        assertThat(jdbc.queryForObject("select count(*) from loft.message", Integer.class))
                .isZero();
        assertThat(jdbc.queryForObject(
                        "select count(*) from loft.conversation_participant where user_id=?", Integer.class, gone.id()))
                .isZero();
        var item = json(api.conversations(luna)).path("items").get(0);
        assertThat(item.path("counterpart").path("deleted").asBoolean()).isTrue();
        assertThat(item.path("unreadCount").asInt()).isZero();
    }

    /**
     * serverA I1: a read whose cursor does not move (a second tab, a read-on-visible re-post) while a send is in flight.
     * The recount must start after the send's participant lock, or it recounts from its pre-wait snapshot, writes 0
     * over the send's +1 and reads the conversation to the latest, which marks the new message's inbox item read.
     */
    @Test
    void aReadThatDoesNotMoveTheCursorKeepsAConcurrentSendUnread() throws Exception {
        Login luna = user("동시루나");
        Login sol = user("동시솔라");
        var first = api.sent(luna, sol.id(), "첫 쪽지");
        String conversation = first.path("conversation").path("id").asText();
        String firstId = first.path("message").path("id").asText();
        messages.read(new UserId(sol.id()), conversation, firstId);

        var ready = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        Future<?> send = holdOpen(
                () -> messages.send(
                        new UserId(luna.id()),
                        sol.id().toString(),
                        "두 번째 쪽지",
                        UUID.randomUUID().toString()),
                ready,
                release);
        assertThat(ready.await(20, TimeUnit.SECONDS)).isTrue();
        Future<MessageService.ReadResult> read =
                pool.submit(() -> messages.read(new UserId(sol.id()), conversation, firstId));
        // The read waits for the send's participant row lock (in the recount, or in the lock taken before it).
        awaitBlockedOnLock("transactionid", "loft.conversation_participant");
        assertThat(read.isDone()).isFalse();
        release.countDown();
        send.get(20, TimeUnit.SECONDS);
        read.get(20, TimeUnit.SECONDS);

        assertThat(jdbc.queryForObject(
                        "select unread_count from loft.conversation_participant where conversation_id=? and user_id=?",
                        Integer.class,
                        conversation,
                        sol.id()))
                .isEqualTo(1);
        com.jeeklee.loft.support.NotificationOutboxTestDelivery.awaitSettled(jdbc);
        assertThat(jdbc.queryForObject(
                        "select count(*) from loft.notification where recipient_id=? and kind='MESSAGE_RECEIVED' and read_at is null",
                        Integer.class,
                        sol.id()))
                .isOne();
        assertThat(json(api.conversations(sol))
                        .path("items")
                        .get(0)
                        .path("unreadCount")
                        .asInt())
                .isEqualTo(1);
    }

    @Test
    void anAppendAtOrBehindTheReadersCursorDoesNotCountAsUnread() {
        Login luna = user("커서루나");
        Login sol = user("커서솔라");
        var a = new UserId(luna.id());
        var b = new UserId(sol.id());
        var tx = new TransactionTemplate(manager);
        Instant now = clock.instant().truncatedTo(java.time.temporal.ChronoUnit.MILLIS);
        // X is minted first (earlier id) but commits after the reader already read past a later message Y.
        String x = new UUID((now.toEpochMilli() << 16) | 0x7000L, 0x8000000000000001L).toString();
        String y = new UUID((now.toEpochMilli() << 16) | 0x7001L, 0x8000000000000001L).toString();
        tx.executeWithoutResult(s -> {
            var c = conversations.getOrCreate(
                    ConversationPair.of(a, b),
                    a,
                    new ConversationId(UUID.randomUUID().toString()),
                    now);
            conversations.append(
                    new Message(new MessageId(y), c.id(), a, MessageBody.stored("Y"), null, false, now),
                    b,
                    now.minus(Duration.ofDays(90)));
            conversations.markRead(c.id(), b, new MessageId(y), now.minus(Duration.ofDays(90)));
            conversations.append(
                    new Message(new MessageId(x), c.id(), a, MessageBody.stored("X"), null, false, now),
                    b,
                    now.minus(Duration.ofDays(90)));
        });
        assertThat(jdbc.queryForObject(
                        "select unread_count from loft.conversation_participant where user_id=?",
                        Integer.class,
                        sol.id()))
                .isZero();
    }

    @Test
    void sendingIntoAQuietConversationRecountsAndSurvivesAConcurrentPurge() throws Exception {
        Login luna = user("조용루나");
        Login sol = user("조용솔라");
        var old = api.sent(sol, luna.id(), "아주 오래전");
        String conversation = old.path("conversation").path("id").asText();
        Timestamp ninetyOneDays = Timestamp.from(clock.instant().minus(Duration.ofDays(91)));
        jdbc.update("update loft.message set created_at=? where conversation_id=?", ninetyOneDays, conversation);
        jdbc.update("update loft.conversation set last_message_at=? where id=?", ninetyOneDays, conversation);

        var ready = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        Future<?> send = holdOpen(
                () -> messages.send(
                        new UserId(sol.id()),
                        luna.id().toString(),
                        "다시 안녕",
                        UUID.randomUUID().toString()),
                ready,
                release);
        assertThat(ready.await(20, TimeUnit.SECONDS)).isTrue();
        Future<MessageRetention.Result> purge = pool.submit(retention::purge);
        // The purge deletes the old message, then waits for the send's participant rows to recount.
        awaitBlockedOnLock("transactionid", "from loft.conversation_participant where conversation_id in");
        release.countDown();
        send.get(20, TimeUnit.SECONDS);
        var result = purge.get(20, TimeUnit.SECONDS);

        assertThat(result.messages()).isEqualTo(1);
        assertThat(result.conversations()).isZero();
        var item = json(api.conversations(luna)).path("items").get(0);
        assertThat(item.path("id").asText()).isEqualTo(conversation);
        assertThat(item.path("unreadCount").asInt()).isEqualTo(1);
        assertThat(item.path("lastMessage").path("preview").asText()).isEqualTo("다시 안녕");
    }

    @Test
    void sendingIntoAQuietConversationRecountsUnread() {
        Login luna = user("재계산루나");
        Login sol = user("재계산솔라");
        var old = api.sent(sol, luna.id(), "옛날");
        String conversation = old.path("conversation").path("id").asText();
        Timestamp ninetyOneDays = Timestamp.from(clock.instant().minus(Duration.ofDays(91)));
        jdbc.update("update loft.message set created_at=? where conversation_id=?", ninetyOneDays, conversation);
        jdbc.update("update loft.conversation set last_message_at=? where id=?", ninetyOneDays, conversation);
        api.sent(sol, luna.id(), "지금");
        assertThat(json(api.conversations(luna))
                        .path("items")
                        .get(0)
                        .path("unreadCount")
                        .asInt())
                .isEqualTo(1);
        // A conversation the purge already deleted is simply created afresh.
        jdbc.update("update loft.message set created_at=? where conversation_id=?", ninetyOneDays, conversation);
        jdbc.update("update loft.conversation set last_message_at=? where id=?", ninetyOneDays, conversation);
        retention.purge();
        var fresh = api.sent(sol, luna.id(), "새 대화");
        assertThat(fresh.path("conversation").path("id").asText()).isNotEqualTo(conversation);
        assertThat(json(api.conversations(luna))
                        .path("items")
                        .get(0)
                        .path("unreadCount")
                        .asInt())
                .isEqualTo(1);
    }
}
