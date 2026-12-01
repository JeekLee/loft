package com.jeeklee.loft.api.realtime;

import static org.assertj.core.api.Assertions.*;

import com.fasterxml.jackson.databind.*;
import com.jeeklee.loft.identity.application.service.AccountService;
import com.jeeklee.loft.identity.domain.model.user.UserId;
import com.jeeklee.loft.protocol.v1.*;
import com.jeeklee.loft.shared.exception.AbstractException;
import com.jeeklee.loft.social.MessageItSupport;
import com.jeeklee.loft.studio.api.realtime.WorldStudioEventPusher;
import com.jeeklee.loft.studio.application.dto.StudioEventCommand;
import com.jeeklee.loft.studio.application.repository.StudioEventRepository;
import com.jeeklee.loft.studio.application.service.*;
import com.jeeklee.loft.studio.domain.model.common.MemberId;
import com.jeeklee.loft.studio.domain.model.event.CancelReason;
import com.jeeklee.loft.studio.domain.model.event.StudioEvent;
import com.jeeklee.loft.studio.domain.model.event.StudioEventKind;
import com.jeeklee.loft.studio.domain.model.event.StudioEventSchedule;
import com.jeeklee.loft.studio.domain.model.event.StudioVenue;
import com.jeeklee.loft.support.*;
import com.jeeklee.loft.world.application.dto.WorldCommand;
import com.jeeklee.loft.world.application.port.StudioDirectory;
import com.jeeklee.loft.world.domain.model.common.ParticipantId;
import java.net.http.HttpResponse;
import java.sql.Timestamp;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.*;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@IntegrationTest
@org.junit.jupiter.api.extension.ExtendWith(com.jeeklee.loft.support.NotificationOutboxTestDelivery.class)
@ActiveProfiles("e2e")
@TestPropertySource(properties = "loft.identity.admin-bootstrap.email=owner@example.com")
class StudioEventApiIT {
    @LocalServerPort
    int port;

    @Autowired
    StudioEventService service;

    @Autowired
    StudioEventRepository repository;

    @Autowired
    StudioEventRetention retention;

    @Autowired
    StudioEventIds ids;

    @Autowired
    StudioEventChanges changes;

    @Autowired
    WorldStudioEventPusher pusher;

    @Autowired
    org.springframework.scheduling.annotation.ScheduledAnnotationBeanPostProcessor scheduled;

    @Autowired
    StudioApplicationService applications;

    @Autowired
    StudioAllocationService allocation;

    @Autowired
    AccountService accounts;

    @Autowired
    com.jeeklee.loft.world.application.port.WorldExecution world;

    @Autowired
    StudioDirectory directory;

    @Autowired
    PlatformTransactionManager manager;

    @Autowired
    JdbcTemplate jdbc;

    @org.springframework.test.context.bean.override.convention.TestBean(methodName = "studioEventClock")
    Clock clock;

    static final java.util.concurrent.atomic.AtomicLong CLOCK_STEP = new java.util.concurrent.atomic.AtomicLong();

    final ObjectMapper json = new ObjectMapper();
    LoftHttp http;
    MessageItSupport.Login admin, owner, other;
    String studio;
    final List<StudioTestClient> clients = new ArrayList<>();

    static Clock studioEventClock() {
        return new StudioEventClock();
    }

    static final class StudioEventClock extends Clock {
        private volatile Instant value = Instant.parse("2026-11-19T12:00:15Z");

        void set(Instant next) {
            value = next;
        }

        @Override
        public Instant instant() {
            return value;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return Clock.fixed(instant(), zone);
        }
    }

    @BeforeEach
    void setup() {
        ((StudioEventClock) clock)
                .set(Instant.parse("2026-11-19T12:00:15Z").plusSeconds(CLOCK_STEP.incrementAndGet() * 3600));
        pusher.flush();
        http = new LoftHttp(port);
        var api = new MessageItSupport(http);
        admin = api.login("owner@example.com", "사장님");
        owner = api.login("g-owner@example.com", "이벤트주인");
        other = api.login("g-other@example.com", "다른사람");
        var approved = allocation.approve(
                applications.submit(new MemberId(owner.id().toString()), "이벤트방", ""),
                new MemberId(admin.id().toString()));
        studio = approved.studioId().value();
        reload();
    }

    @AfterEach
    void close() throws Exception {
        for (var c : clients) {
            c.close();
            world.tell(new WorldCommand.Leave(
                    new ParticipantId(c.selfId == null ? owner.id().toString() : c.selfId)));
        }
    }

    void reload() {
        var d = directory.load();
        world.tell(new WorldCommand.LoadDirectory(d.studios(), d.floors()));
    }

    StudioEventCommand command(int day, String start, String end) {
        return new StudioEventCommand(
                "공연",
                StudioEventKind.PERFORMANCE,
                "함께 들어요",
                LocalDate.now(clock.withZone(StudioEventSchedule.KST)).plusDays(day),
                start,
                end,
                true,
                UUID.randomUUID());
    }

    String payload(int day, String start, String end) throws Exception {
        var c = command(day, start, end);
        return json.writeValueAsString(Map.of(
                "title",
                c.title(),
                "kind",
                c.kind().name(),
                "description",
                c.description(),
                "date",
                c.date().toString(),
                "start",
                start,
                "end",
                end,
                "notifyFriends",
                true,
                "clientId",
                c.clientId().toString()));
    }

    JsonNode tree(HttpResponse<String> r) throws Exception {
        return json.readTree(r.body());
    }

    void code(HttpResponse<String> r, int status, String code) throws Exception {
        assertThat(r.statusCode()).as(r.body()).isEqualTo(status);
        assertThat(tree(r).path("code").asText()).isEqualTo(code);
    }

    StudioEvent future() {
        return service.create(owner.id(), studio, false, command(1, "21:00", "22:00"));
    }

    StudioEvent live() {
        var now = clock.instant().truncatedTo(ChronoUnit.MINUTES).atZone(StudioEventSchedule.KST);
        return service.create(
                owner.id(),
                studio,
                false,
                new StudioEventCommand(
                        "공연",
                        StudioEventKind.JAM,
                        "",
                        now.toLocalDate(),
                        now.toLocalTime().toString().substring(0, 5),
                        now.plusHours(1).toLocalTime().toString().substring(0, 5),
                        false,
                        UUID.randomUUID()));
    }

    StudioTestClient socket(MessageItSupport.Login user, boolean join) throws Exception {
        var c = StudioTestClient.connect(port, user.cookie());
        if (join) c.join();
        clients.add(c);
        return c;
    }

    @org.springframework.test.context.bean.override.mockito.MockitoSpyBean
    com.jeeklee.loft.social.application.service.StudioEventInvitations invitations;

    @Autowired
    CommittedEventRecorder committed;

    void befriend(UUID a, UUID b) {
        jdbc.update(
                "insert into loft.social_friendships(user_low,user_high,created_at) values "
                        + "(least(?::uuid,?::uuid),greatest(?::uuid,?::uuid),?)",
                a,
                b,
                a,
                b,
                Timestamp.from(clock.instant()));
    }

    @Test
    void ownerCreateDeliversInviteCardsToEligibleFriendsAndReplyRemainsOrdinaryText() throws Exception {
        var api = new MessageItSupport(http);
        var second = api.login("invite-second@example.com", "둘째친구");
        var nobody = api.login("invite-nobody@example.com", "수신거절");
        befriend(owner.id(), other.id());
        befriend(owner.id(), second.id());
        befriend(owner.id(), nobody.id());
        api.receive(nobody, "NOBODY");
        var old = api.sent(other, owner.id(), "안녕")
                .path("conversation")
                .path("id")
                .asText();
        var ownerTab = socket(owner, false);
        var otherTab = socket(other, false);
        var secondTab = socket(second, false);
        String body = payload(1, "21:00", "22:00");
        var response = http.send("POST", "/api/me/studio/gatherings", owner.cookie(), body, true);
        assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
        var created = tree(response);
        var id = created.path("gathering").path("id").asText();
        assertThat(created.path("invitedCount").asInt()).isEqualTo(2);
        assertThat(created.path("gathering").path("invitedCount").asInt()).isEqualTo(2);
        assertThat(tree(http.get("/api/me/studio/gatherings", owner.cookie()))
                        .path("friendCount")
                        .asInt())
                .isEqualTo(3);
        for (var tab : List.of(ownerTab, otherTab, secondTab)) {
            var push = tab.next(ServerMessage::hasMessagesChanged).getMessagesChanged();
            assertThat(push.getAddedList()).singleElement().satisfies(m -> {
                assertThat(m.getKind()).isEqualTo("GATHERING_INVITE");
                assertThat(m.getGatheringId()).isEqualTo(id);
                assertThat(m.getBody()).isEqualTo("공연");
            });
            assertThat(push.getConversation().getLastMessage().getKind()).isEqualTo("GATHERING_INVITE");
            assertThat(push.getConversation().getLastMessage().getPreview()).isEqualTo("이벤트 초대: 공연");
        }
        assertThat(jdbc.queryForObject(
                        "select count(*) from loft.message where kind='GATHERING_INVITE'", Integer.class))
                .isEqualTo(2);
        assertThat(jdbc.queryForObject(
                        "select count(*) from loft.message where kind='GATHERING_INVITE' and counts_toward_quota",
                        Integer.class))
                .isZero();
        var thread = tree(api.thread(other, old));
        assertThat(thread.path("items").get(0).path("kind").asText()).isEqualTo("GATHERING_INVITE");
        assertThat(thread.path("items").get(0).path("gatheringId").asText()).isEqualTo(id);
        assertThat(thread.path("conversation").path("unreadCount").asInt()).isOne();
        assertThat(tree(api.conversations(nobody)).path("items")).isEmpty();
        assertThat(jdbc.queryForObject(
                        "select payload->>'preview' from loft.notification where recipient_id=? and actor_id=? and kind='MESSAGE_RECEIVED'",
                        String.class,
                        other.id(),
                        owner.id()))
                .isEqualTo("이벤트 초대: 공연");
        var replay = tree(http.send("POST", "/api/me/studio/gatherings", owner.cookie(), body, true));
        assertThat(replay.path("invitedCount").asInt()).isEqualTo(2);
        assertThat(jdbc.queryForObject(
                        "select count(*) from loft.message where kind='GATHERING_INVITE'", Integer.class))
                .isEqualTo(2);
        // Normal TEXT replies use the same existing conversation and the usual policy/budgets.
        var reply = api.sent(other, owner.id(), "시간 맞춰 갈게요");
        assertThat(reply.path("message").path("kind").asText()).isEqualTo("TEXT");
        assertThat(reply.path("message").path("gatheringId").isNull()).isTrue();
        assertThat(reply.path("conversation").path("id").asText()).isEqualTo(old);
        var edit = tree(http.send(
                "PUT",
                "/api/me/studio/gatherings/" + id,
                owner.cookie(),
                body.substring(0, body.length() - 1) + ",\"version\":0}",
                true));
        assertThat(edit.path("version").asInt()).isOne();
        var cancel = http.send(
                "POST", "/api/me/studio/gatherings/" + id + "/cancel", owner.cookie(), "{\"version\":1}", true);
        assertThat(cancel.statusCode()).as(cancel.body()).isEqualTo(200);
        assertThat(tree(http.get("/api/gatherings/" + id, other.cookie()))
                        .path("state")
                        .asText())
                .isEqualTo("CANCELLED");
        assertThat(tree(api.thread(other, old)).path("items")).hasSize(3);
        assertThat(jdbc.queryForObject(
                        "select count(*) from loft.message where kind='GATHERING_INVITE'", Integer.class))
                .isEqualTo(2);
        assertThat(committed.events().stream()
                        .filter(e -> e instanceof com.jeeklee.loft.social.application.event.MessageSent s
                                && s.preview().equals("이벤트 초대: 공연")))
                .hasSize(2);
    }

    @Test
    void takedownRedactsButOwnerDeletionUsesTheExistingTombstoneRule() throws Exception {
        var api = new MessageItSupport(http);
        befriend(owner.id(), other.id());
        var created = tree(
                http.send("POST", "/api/me/studio/gatherings", owner.cookie(), payload(1, "21:00", "22:00"), true));
        String id = created.path("gathering").path("id").asText();
        var conversation =
                tree(api.conversations(other)).path("items").get(0).path("id").asText();
        com.jeeklee.loft.support.NotificationOutboxTestDelivery.awaitSettled(jdbc);
        var tab = socket(other, false);
        var response =
                http.send("POST", "/api/admin/gatherings/" + id + "/takedown", admin.cookie(), "{\"version\":0}", true);
        com.jeeklee.loft.support.NotificationOutboxTestDelivery.awaitSettled(jdbc);
        assertThat(jdbc.queryForObject(
                        "select payload->>'preview' from loft.notification where recipient_id=? and actor_id=? and kind='MESSAGE_RECEIVED'",
                        String.class,
                        other.id(),
                        owner.id()))
                .isEqualTo("이벤트 초대");
        var inbox = tab.next(ServerMessage::hasNotificationsChanged).getNotificationsChanged();
        assertThat(inbox.getUpsertedList()).singleElement().satisfies(n -> {
            assertThat(n.getMessage().getPreview()).isEqualTo("이벤트 초대");
            assertThat(n.getMessage().getCount()).isOne();
        });
        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        var thread = tree(api.thread(other, conversation));
        assertThat(thread.path("items").get(0).path("body").asText()).isEmpty();
        assertThat(thread.path("items").get(0).path("gatheringId").asText()).isEqualTo(id);
        assertThat(thread.path("conversation")
                        .path("lastMessage")
                        .path("preview")
                        .asText())
                .isEqualTo("이벤트 초대");
        assertThat(tree(http.get("/api/gatherings/" + id, other.cookie())).has("title"))
                .isFalse();
        assertThat(http.send("DELETE", "/api/me", owner.cookie(), null, true).statusCode())
                .isEqualTo(204);
        var tomb = tree(api.thread(other, conversation));
        assertThat(tomb.path("items")).isEmpty();
        assertThat(tomb.path("conversation").path("counterpart").path("deleted").asBoolean())
                .isTrue();
        assertThat(tomb.path("conversation").path("lastMessage").isNull()).isTrue();
    }

    @Test
    void takedownPushesEveryRedactedInvitationToBothParticipantsEvenBehindNewerText() throws Exception {
        var api = new MessageItSupport(http);
        var second = api.login("redact-push-second@example.com", "둘째수신자");
        befriend(owner.id(), other.id());
        befriend(owner.id(), second.id());
        var created = tree(
                http.send("POST", "/api/me/studio/gatherings", owner.cookie(), payload(1, "21:00", "22:00"), true));
        String id = created.path("gathering").path("id").asText();
        api.sent(owner, other.id(), "대화 이어가기");
        var ownerTab = socket(owner, false);
        var otherTab = socket(other, false);
        var secondTab = socket(second, false);
        var response =
                http.send("POST", "/api/admin/gatherings/" + id + "/takedown", admin.cookie(), "{\"version\":0}", true);
        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        var conversations = new HashSet<String>();
        for (int n = 0; n < 2; n++) {
            var push = ownerTab.next(ServerMessage::hasMessagesChanged).getMessagesChanged();
            assertThat(push.getAddedList()).isEmpty();
            assertThat(push.getRedactedList()).singleElement().satisfies(r -> {
                assertThat(r.getMessage().getBody()).isEmpty();
                assertThat(r.getMessage().getKind()).isEqualTo("GATHERING_INVITE");
                assertThat(r.getMessage().getGatheringId()).isEqualTo(id);
                assertThat(r.getPreview()).isEqualTo("이벤트 초대");
                conversations.add(r.getMessage().getConversationId());
            });
        }
        assertThat(conversations).hasSize(2);
        for (var tab : List.of(otherTab, secondTab)) {
            var push = tab.next(ServerMessage::hasMessagesChanged).getMessagesChanged();
            assertThat(push.getRedactedList()).singleElement().satisfies(r -> {
                assertThat(r.getMessage().getBody()).isEmpty();
                assertThat(r.getMessage().getGatheringId()).isEqualTo(id);
                assertThat(conversations).contains(r.getMessage().getConversationId());
            });
        }
        assertThat(tree(api.conversations(other))
                        .path("items")
                        .get(0)
                        .path("lastMessage")
                        .path("preview")
                        .asText())
                .isEqualTo("대화 이어가기");
    }

    @Test
    void partialFanoutFailureStillRedactsLateCommittedRecipientsAndReturnsZero() throws Exception {
        var api = new MessageItSupport(http);
        var late = api.login("partial-late@example.com", "늦은친구");
        var failed = api.login("partial-failed@example.com", "마지막친구");
        befriend(owner.id(), other.id());
        befriend(owner.id(), late.id());
        befriend(owner.id(), failed.id());
        var entered = new CountDownLatch(1);
        var resume = new CountDownLatch(1);
        var gatheringId = new java.util.concurrent.atomic.AtomicReference<String>();
        org.mockito.Mockito.doAnswer(call -> {
                    Collection<?> recipients = call.getArgument(3);
                    if (recipients.size() != 3) return call.callRealMethod();
                    String id = call.getArgument(1);
                    String title = call.getArgument(2);
                    gatheringId.set(id);
                    assertThat(invitations.send(owner.id(), id, title, List.of(other.id())))
                            .isOne();
                    entered.countDown();
                    assertThat(resume.await(10, TimeUnit.SECONDS)).isTrue();
                    // This commit is after TAKEDOWN, so only the failure finalizer can neutralize it.
                    assertThat(invitations.send(owner.id(), id, title, List.of(late.id())))
                            .isOne();
                    throw new IllegalStateException("third recipient delivery failed");
                })
                .when(invitations)
                .send(
                        org.mockito.ArgumentMatchers.eq(owner.id()),
                        org.mockito.ArgumentMatchers.anyString(),
                        org.mockito.ArgumentMatchers.anyString(),
                        org.mockito.ArgumentMatchers.anyCollection());
        String body = payload(1, "21:00", "22:00");
        var pool = Executors.newSingleThreadExecutor();
        var creating = pool.submit(() -> http.send("POST", "/api/me/studio/gatherings", owner.cookie(), body, true));
        try {
            assertThat(entered.await(10, TimeUnit.SECONDS)).isTrue();
            var removed = http.send(
                    "POST",
                    "/api/admin/gatherings/" + gatheringId.get() + "/takedown",
                    admin.cookie(),
                    "{\"version\":0}",
                    true);
            assertThat(removed.statusCode()).as(removed.body()).isEqualTo(200);
            resume.countDown();
            var response = creating.get(10, TimeUnit.SECONDS);
            assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
            assertThat(tree(response).path("invitedCount").asInt()).isZero();
            for (var friend : List.of(other, late)) {
                var conversation = tree(api.conversations(friend)).path("items").get(0);
                assertThat(conversation.path("lastMessage").path("preview").asText())
                        .isEqualTo("이벤트 초대");
                assertThat(tree(api.thread(friend, conversation.path("id").asText()))
                                .path("items")
                                .get(0)
                                .path("body")
                                .asText())
                        .isEmpty();
                assertThat(jdbc.queryForObject(
                                "select payload->>'preview' from loft.notification where recipient_id=? and actor_id=? and kind='MESSAGE_RECEIVED'",
                                String.class,
                                friend.id(),
                                owner.id()))
                        .isEqualTo("이벤트 초대");
            }
            var stored = tree(http.get("/api/me/studio/gatherings/past", owner.cookie()))
                    .path("items")
                    .get(0);
            assertThat(stored.path("cancelReason").asText()).isEqualTo("TAKEDOWN");
            assertThat(stored.path("invitedCount").asInt()).isZero();
            assertThat(tree(api.conversations(failed)).path("items")).isEmpty();
        } finally {
            resume.countDown();
            pool.shutdownNow();
        }
    }

    @Test
    void takedownDuringFanoutLeavesNoTitleInMessagesSummariesOrInboxAfterBothRequests() throws Exception {
        befriend(owner.id(), other.id());
        var entered = new CountDownLatch(1);
        var resume = new CountDownLatch(1);
        var gatheringId = new java.util.concurrent.atomic.AtomicReference<String>();
        org.mockito.Mockito.doAnswer(call -> {
                    gatheringId.set(call.getArgument(1));
                    entered.countDown();
                    assertThat(resume.await(10, TimeUnit.SECONDS)).isTrue();
                    return call.callRealMethod();
                })
                .when(invitations)
                .send(
                        org.mockito.ArgumentMatchers.eq(owner.id()),
                        org.mockito.ArgumentMatchers.anyString(),
                        org.mockito.ArgumentMatchers.anyString(),
                        org.mockito.ArgumentMatchers.anyCollection());
        var pool = Executors.newSingleThreadExecutor();
        String body = payload(1, "21:00", "22:00");
        var creating = pool.submit(() -> http.send("POST", "/api/me/studio/gatherings", owner.cookie(), body, true));
        try {
            assertThat(entered.await(10, TimeUnit.SECONDS)).isTrue();
            var takenDown = http.send(
                    "POST",
                    "/api/admin/gatherings/" + gatheringId.get() + "/takedown",
                    admin.cookie(),
                    "{\"version\":0}",
                    true);
            assertThat(takenDown.statusCode()).as(takenDown.body()).isEqualTo(200);
            resume.countDown();
            var response = creating.get(10, TimeUnit.SECONDS);
            assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
            assertThat(tree(response).path("invitedCount").asInt()).isOne();
            assertThat(tree(response).path("gathering").path("state").asText()).isEqualTo("CANCELLED");
            var api = new MessageItSupport(http);
            var conversation = tree(api.conversations(other)).path("items").get(0);
            assertThat(conversation.path("lastMessage").path("preview").asText())
                    .isEqualTo("이벤트 초대");
            assertThat(tree(api.thread(other, conversation.path("id").asText()))
                            .path("items")
                            .get(0)
                            .path("body")
                            .asText())
                    .isEmpty();
            assertThat(jdbc.queryForObject(
                            "select payload->>'preview' from loft.notification where recipient_id=? and actor_id=? and kind='MESSAGE_RECEIVED'",
                            String.class,
                            other.id(),
                            owner.id()))
                    .isEqualTo("이벤트 초대");
            assertThat(jdbc.queryForObject(
                            "select invited_count from loft.studio_event where id=?", Integer.class, gatheringId.get()))
                    .isOne();
        } finally {
            resume.countDown();
            pool.shutdownNow();
        }
    }

    @Test
    void concurrentInvitationsShareTheM22PairLocksAndTheRollingCapSurvivesRealPersistence() throws Exception {
        befriend(owner.id(), other.id());
        var pool = Executors.newFixedThreadPool(2);
        var ready = new CountDownLatch(2);
        var go = new CountDownLatch(1);
        try {
            Callable<Integer> send = () -> {
                ready.countDown();
                assertThat(go.await(5, TimeUnit.SECONDS)).isTrue();
                return invitations.send(owner.id(), "cap-gathering", "공연", List.of(other.id()));
            };
            var a = pool.submit(send);
            var b = pool.submit(send);
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            go.countDown();
            assertThat(a.get(10, TimeUnit.SECONDS) + b.get(10, TimeUnit.SECONDS))
                    .isOne();
        } finally {
            go.countDown();
            pool.shutdownNow();
        }
        assertThat(invitations.send(owner.id(), "another-gathering", "공연", List.of(other.id())))
                .isZero();
        ((StudioEventClock) clock)
                .set(clock.instant().plus(Duration.ofHours(24)).minusMillis(1));
        assertThat(invitations.send(owner.id(), "another-gathering", "공연", List.of(other.id())))
                .isZero();
        ((StudioEventClock) clock).set(clock.instant().plusMillis(1));
        assertThat(invitations.send(owner.id(), "cap-gathering", "공연", List.of(other.id())))
                .isZero();
        assertThat(invitations.send(owner.id(), "another-gathering", "공연", List.of(other.id())))
                .isOne();
        CLOCK_STEP.addAndGet(25); // Next test's injected clock must remain beyond IDs minted here.
        assertThat(jdbc.queryForObject(
                        "select count(*) from loft.message where kind='GATHERING_INVITE'", Integer.class))
                .isEqualTo(2);
    }

    @Test
    void adminCreateNeverFansOutEvenWhenNotifyFriendsWasSubmitted() throws Exception {
        befriend(admin.id(), other.id());
        var response = http.send(
                "POST", "/api/admin/gatherings?venue=public-2", admin.cookie(), payload(1, "21:00", "22:00"), true);
        assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
        assertThat(tree(response).path("invitedCount").asInt()).isZero();
        assertThat(jdbc.queryForObject("select count(*) from loft.message", Integer.class))
                .isZero();
    }

    @Test
    void studioVisibleListExcludesOtherVenuesCancelledEndedAndBeyondHorizon() throws Exception {
        var running = live();
        var scheduled = future();
        var cancelled = service.create(owner.id(), studio, false, command(2, "21:00", "22:00"));
        service.cancel(owner.id(), cancelled.id().value(), false, 0);
        var ended = service.create(owner.id(), studio, false, command(3, "21:00", "22:00"));
        jdbc.update(
                "update loft.studio_event set starts_at=?,ends_at=? where id=?",
                Timestamp.from(clock.instant().minusSeconds(7200)),
                Timestamp.from(clock.instant().minusSeconds(3600)),
                ended.id().value());
        var far = service.create(owner.id(), studio, false, command(4, "21:00", "22:00"));
        jdbc.update(
                "update loft.studio_event set starts_at=?,ends_at=? where id=?",
                Timestamp.from(clock.instant().plus(Duration.ofDays(31))),
                Timestamp.from(clock.instant().plus(Duration.ofDays(31)).plusSeconds(3600)),
                far.id().value());
        service.create(admin.id(), "public-2", true, command(1, "21:00", "22:00"));
        service.create(admin.id(), "public-1", true, command(1, "21:00", "22:00"));
        var response = tree(http.get("/api/studios/" + studio + "/gatherings", other.cookie()));
        List<String> ids = new ArrayList<>();
        response.path("items").forEach(item -> ids.add(item.path("id").asText()));
        assertThat(ids).containsExactly(running.id().value(), scheduled.id().value());
        assertThat(tree(http.get("/api/studios/missing/gatherings", other.cookie()))
                        .path("items"))
                .isEmpty();
        assertThat(tree(http.get("/api/gatherings", other.cookie())).path("items"))
                .hasSize(4);
    }

    @Test
    void ownerRestCrudIdempotencyAndShapes() throws Exception {
        String base = "/api/me/studio/gatherings";
        String body = payload(1, "21:00", "22:00");
        var created = http.send("POST", base, owner.cookie(), body, true);
        assertThat(created.statusCode()).as(created.body()).isEqualTo(201);
        var g = tree(created).path("gathering");
        String id = g.path("id").asText();
        assertThat(g.path("venue").path("studioId").asText()).isEqualTo(studio);
        assertThat(g.path("notifyFriends").asBoolean()).isTrue();
        assertThat(tree(created).path("invitedCount").asInt()).isZero();
        assertThat(tree(http.send("POST", base, owner.cookie(), body, true))
                        .path("gathering")
                        .path("id")
                        .asText())
                .isEqualTo(id);
        var list = tree(http.get(base, owner.cookie()));
        assertThat(list.path("scheduledCount").asInt()).isEqualTo(1);
        assertThat(list.path("maxScheduled").asInt()).isEqualTo(5);
        assertThat(list.path("serverNow").isTextual()).isTrue();
        assertThat(list.path("nextChangeAt").asText())
                .isEqualTo(g.path("startsAt").asText());
        var edit = (com.fasterxml.jackson.databind.node.ObjectNode) json.readTree(body);
        edit.put("version", 0).put("title", "고친 공연");
        assertThat(http.send("PUT", base + "/" + id, owner.cookie(), edit.toString(), true)
                        .statusCode())
                .isEqualTo(200);
        code(http.send("POST", base + "/" + id + "/cancel", owner.cookie(), "{\"version\":0}", true), 409, "GTH-008");
        assertThat(http.send("POST", base + "/" + id + "/cancel", owner.cookie(), "{\"version\":1}", true)
                        .statusCode())
                .isEqualTo(200);
        assertThat(tree(http.get(base + "/past", owner.cookie())).path("items")).hasSize(1);
        assertThat(tree(http.get("/api/gatherings/" + id, other.cookie()))
                        .path("state")
                        .asText())
                .isEqualTo("CANCELLED");
        assertThat(tree(http.get("/api/gatherings/" + id, other.cookie())).has("invitedCount"))
                .isFalse();
    }

    @Test
    void hallIsNotAnAdminVenueAndSchemaStoresOnlyStudioIds() throws Exception {
        code(
                http.send(
                        "POST", "/api/admin/gatherings?venue=hall", admin.cookie(), payload(1, "21:00", "22:00"), true),
                403,
                "GTH-012");
        code(http.get("/api/admin/gatherings?venue=hall", admin.cookie()), 403, "GTH-012");
        code(http.get("/api/admin/gatherings/past?venue=hall", admin.cookie()), 403, "GTH-012");
        assertThat(jdbc.queryForObject("select to_regclass('loft.gathering')", String.class))
                .isNull();
        assertThat(jdbc.queryForList(
                        "select conname from pg_constraint where conrelid='loft.studio_event'::regclass", String.class))
                .contains("studio_event_pkey", "studio_event_no_overlap")
                .allMatch(name -> name.startsWith("studio_event_"));
        assertThat(jdbc.queryForList(
                        "select indexname from pg_indexes where schemaname='loft' and tablename='studio_event'",
                        String.class))
                .contains(
                        "studio_event_client_uniq",
                        "studio_event_venue_starts_idx",
                        "studio_event_visible_end_idx",
                        "studio_event_past_idx",
                        "studio_event_purge_idx")
                .allMatch(name -> name.startsWith("studio_event_"));
        assertThat(jdbc.queryForList(
                        "select column_name from information_schema.columns where table_schema='loft' and table_name='message'",
                        String.class))
                .contains("gathering_id");
        assertThat(jdbc.queryForList(
                        "select indexname from pg_indexes where schemaname='loft' and tablename='message'",
                        String.class))
                .contains("message_gathering_conversation_uq", "message_invitation_cap_idx");
        assertThat(jdbc.queryForList(
                        "select column_name from information_schema.columns where table_schema='loft' and table_name='studio_event'",
                        String.class))
                .contains("studio_id")
                .doesNotContain("venue_kind", "venue_key");
        assertThat(jdbc.queryForObject(
                        "select is_nullable from information_schema.columns where table_schema='loft' and table_name='studio_event' and column_name='studio_id'",
                        String.class))
                .isEqualTo("NO");
        var event = future();
        assertThatThrownBy(() -> jdbc.update(
                        "update loft.studio_event set studio_id=null where id=?",
                        event.id().value()))
                .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
    }

    @Test
    void publicAndAdminRoutesModerationTombstoneAndCounts() throws Exception {
        var own = future();
        String adminBase = "/api/admin/gatherings";
        var venueList = tree(http.get(adminBase + "/venues", admin.cookie()));
        assertThat(venueList.path("items")).hasSize(2);
        assertThat(venueList.path("serverNow").asText())
                .isEqualTo(clock.instant().toString());
        assertThat(venueList.path("nextChangeAt").isNull()).isTrue();
        for (String key : List.of("public-1", "public-2")) {
            var response =
                    http.send("POST", adminBase + "?venue=" + key, admin.cookie(), payload(1, "21:00", "22:00"), true);
            assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
            String id = tree(response).path("gathering").path("id").asText();
            assertThat(tree(response).path("gathering").has("notifyFriends")).isFalse();
            assertThat(http.get(adminBase + "?venue=" + key, admin.cookie()).statusCode())
                    .isEqualTo(200);
            assertThat(http.get(adminBase + "/past?venue=" + key, admin.cookie())
                            .statusCode())
                    .isEqualTo(200);
            var form = (com.fasterxml.jackson.databind.node.ObjectNode) json.readTree(payload(1, "21:00", "23:00"));
            form.put("version", 0);
            assertThat(http.send("PUT", adminBase + "/" + id, admin.cookie(), form.toString(), true)
                            .statusCode())
                    .isEqualTo(200);
            assertThat(http.send("POST", adminBase + "/" + id + "/cancel", admin.cookie(), "{\"version\":1}", true)
                            .statusCode())
                    .isEqualTo(200);
        }
        assertThat(tree(http.get("/api/gatherings", other.cookie())).path("items"))
                .hasSize(1);
        assertThat(tree(http.get("/api/studios/" + studio + "/gatherings", other.cookie()))
                        .path("items"))
                .hasSize(1);
        assertThat(tree(http.get(adminBase + "/counts", admin.cookie()))
                        .path(studio)
                        .asInt())
                .isEqualTo(1);
        assertThat(tree(http.get("/api/admin/studios/" + studio + "/gatherings", admin.cookie()))
                        .path("items"))
                .hasSize(1);
        assertThat(http.send("POST", adminBase + "/" + own.id() + "/takedown", admin.cookie(), "{\"version\":0}", true)
                        .statusCode())
                .isEqualTo(200);
        assertThat(tree(http.get("/api/gatherings/" + own.id(), other.cookie())))
                .isEqualTo(json.readTree("{\"id\":\"" + own.id() + "\",\"state\":\"CANCELLED\",\"takenDown\":true}"));
    }

    @Test
    void allAdminPathsRequireCurrentDatabaseRole() throws Exception {
        var g = future();
        for (String path : List.of(
                "/api/admin/gatherings/venues",
                "/api/admin/gatherings?venue=public-2",
                "/api/admin/gatherings/past?venue=public-2",
                "/api/admin/gatherings/counts",
                "/api/admin/studios/" + studio + "/gatherings")) code(http.get(path, other.cookie()), 403, "SEC-001");
        code(
                http.send(
                        "POST",
                        "/api/admin/gatherings?venue=public-2",
                        other.cookie(),
                        payload(1, "21:00", "22:00"),
                        true),
                403,
                "SEC-001");
        for (String op : List.of("cancel", "end", "takedown"))
            code(
                    http.send(
                            "POST",
                            "/api/admin/gatherings/" + g.id() + "/" + op,
                            other.cookie(),
                            "{\"version\":0}",
                            true),
                    403,
                    "SEC-001");
        jdbc.update("update loft.users set role='USER' where id=?", admin.id().toString());
        code(http.get("/api/admin/gatherings/venues", admin.cookie()), 403, "COM-403");
    }

    @Test
    void restRefusesTextScheduleCapOverlapWrongStateAndForeignOwner() throws Exception {
        String base = "/api/me/studio/gatherings";
        code(http.send("POST", base, other.cookie(), payload(1, "21:00", "22:00"), true), 403, "GTH-012");
        code(http.send("POST", base, owner.cookie(), payload(-1, "21:00", "22:00"), true), 400, "GTH-002");
        code(http.send("POST", base, owner.cookie(), payload(31, "21:00", "22:00"), true), 400, "GTH-003");
        code(http.send("POST", base, owner.cookie(), payload(1, "21:00", "21:29"), true), 400, "GTH-004");
        code(http.send("POST", base, owner.cookie(), payload(1, "09:00", "21:01"), true), 400, "GTH-005");
        var bad = (com.fasterxml.jackson.databind.node.ObjectNode) json.readTree(payload(1, "21:00", "22:00"));
        bad.put("title", "");
        code(http.send("POST", base, owner.cookie(), bad.toString(), true), 400, "GTH-001");
        var g = future();
        code(http.send("POST", base, owner.cookie(), payload(1, "21:30", "22:30"), true), 409, "GTH-007");
        code(http.send("POST", base + "/" + g.id() + "/end", owner.cookie(), "{\"version\":0}", true), 409, "GTH-011");
        for (int d = 2; d <= 5; d++) service.create(owner.id(), studio, false, command(d, "21:00", "22:00"));
        code(http.send("POST", base, owner.cookie(), payload(6, "21:00", "22:00"), true), 409, "GTH-006");
        code(http.get("/api/gatherings/missing", owner.cookie()), 404, "GTH-009");
        var another = allocation.approve(
                applications.submit(new MemberId(other.id().toString()), "다른방", ""),
                new MemberId(admin.id().toString()));
        assertThat(another.studioId().value()).isNotEqualTo(studio);
        code(
                http.send("POST", base + "/" + g.id() + "/cancel", other.cookie(), "{\"version\":0}", true),
                403,
                "GTH-010");
    }

    @Test
    void concurrentOverlapHasOneWinnerAndDatabaseBackstopWorksWithoutServiceChecks() throws Exception {
        try (var pool = Executors.newFixedThreadPool(2)) {
            var ready = new CountDownLatch(2);
            var go = new CountDownLatch(1);
            List<Future<Boolean>> attempts = new ArrayList<>();
            for (int i = 0; i < 2; i++)
                attempts.add(pool.submit(() -> {
                    ready.countDown();
                    assertThat(go.await(10, TimeUnit.SECONDS)).isTrue();
                    try {
                        future();
                        return true;
                    } catch (AbstractException e) {
                        assertThat(e.errorCode().getCode()).isEqualTo("GTH-007");
                        return false;
                    }
                }));
            assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
            go.countDown();
            int winners = 0;
            for (var f : attempts) if (f.get(10, TimeUnit.SECONDS)) winners++;
            assertThat(winners).isEqualTo(1);
        }
        var c = command(1, "21:30", "22:30");
        var bypass = StudioEvent.create(
                ids.gathering(ids.next()),
                new StudioVenue(studio),
                owner.id(),
                owner.id(),
                c.kind(),
                c.title(),
                c.description(),
                StudioEventSchedule.form(c.date(), c.start(), c.end()),
                false,
                c.clientId(),
                clock.instant());
        assertThatThrownBy(() -> new TransactionTemplate(manager).execute(s -> repository.save(bypass)))
                .isInstanceOfSatisfying(
                        AbstractException.class,
                        e -> assertThat(e.errorCode().getCode()).isEqualTo("GTH-007"));
        assertThat(jdbc.queryForObject("select count(*) from loft.studio_event", Integer.class))
                .isEqualTo(1);
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(ints = {0, 60})
    void endEarlyMidMinuteAllowsReplacementInTheCurrentMinute(int elapsed) throws Exception {
        var minute = clock.instant().truncatedTo(ChronoUnit.MINUTES);
        ((StudioEventClock) clock).set(minute);
        var start = minute.atZone(StudioEventSchedule.KST);
        var first = http.send(
                "POST",
                "/api/me/studio/gatherings",
                owner.cookie(),
                payload(
                        0,
                        start.toLocalTime().toString(),
                        start.plusHours(1).toLocalTime().toString()),
                true);
        assertThat(first.statusCode()).as(first.body()).isEqualTo(201);
        var id = tree(first).path("gathering").path("id").asText();
        ((StudioEventClock) clock).set(minute.plusSeconds(elapsed + 43));
        var ended =
                http.send("POST", "/api/me/studio/gatherings/" + id + "/end", owner.cookie(), "{\"version\":0}", true);
        assertThat(ended.statusCode()).as(ended.body()).isEqualTo(200);
        assertThat(tree(ended).path("state").asText()).isEqualTo("ENDED");
        assertThat(repository.find(id).orElseThrow().schedule().effectiveEnd()).isEqualTo(minute.plusSeconds(elapsed));
        var next = clock.instant().atZone(StudioEventSchedule.KST).truncatedTo(ChronoUnit.MINUTES);
        var created = http.send(
                "POST",
                "/api/me/studio/gatherings",
                owner.cookie(),
                payload(
                        0,
                        next.toLocalTime().toString(),
                        next.plusHours(1).toLocalTime().toString()),
                true);
        assertThat(created.statusCode()).as(created.body()).isEqualTo(201);
    }

    @Test
    void liveEditEndEarlyAndNextCreateFreeVenue() throws Exception {
        var g = live();
        var at = g.schedule().startsAt().atZone(StudioEventSchedule.KST);
        var form = json.createObjectNode()
                .put("title", "수정")
                .put("kind", "LISTENING")
                .put("description", "")
                .put("date", at.toLocalDate().toString())
                .put("start", at.toLocalTime().toString().substring(0, 5))
                .put("end", at.plusHours(2).toLocalTime().toString().substring(0, 5))
                .put("version", 0);
        assertThat(http.send("PUT", "/api/me/studio/gatherings/" + g.id(), owner.cookie(), form.toString(), true)
                        .statusCode())
                .isEqualTo(200);
        code(
                http.send(
                        "POST",
                        "/api/me/studio/gatherings/" + g.id() + "/cancel",
                        owner.cookie(),
                        "{\"version\":1}",
                        true),
                409,
                "GTH-011");
        assertThat(http.send(
                                "POST",
                                "/api/me/studio/gatherings/" + g.id() + "/end",
                                owner.cookie(),
                                "{\"version\":1}",
                                true)
                        .statusCode())
                .isEqualTo(200);
        var start = at.plusMinutes(1);
        service.create(
                owner.id(),
                studio,
                false,
                new StudioEventCommand(
                        "다음",
                        StudioEventKind.JAM,
                        "",
                        start.toLocalDate(),
                        start.toLocalTime().toString().substring(0, 5),
                        start.plusHours(1).toLocalTime().toString().substring(0, 5),
                        false,
                        UUID.randomUUID()));
    }

    @Test
    void returnRevocationAndAccountDeletionCancel() throws Exception {
        var g = future();
        allocation.returnStudio(new MemberId(owner.id().toString()));
        assertThat(repository.find(g.id().value()).orElseThrow().cancelReason()).isEqualTo(CancelReason.STUDIO_CLOSED);
        var next = allocation.approve(
                applications.submit(new MemberId(owner.id().toString()), "다시방", ""),
                new MemberId(admin.id().toString()));
        studio = next.studioId().value();
        g = future();
        accounts.delete(new UserId(owner.id().toString()));
        assertThat(repository.find(g.id().value()).orElseThrow().cancelReason()).isEqualTo(CancelReason.OWNER_DELETED);
    }

    @Test
    void revocationCancelsActiveGatherings() {
        var gathering = future();
        allocation.revoke(
                new com.jeeklee.loft.studio.domain.model.studio.StudioId(studio),
                new MemberId(admin.id().toString()),
                "회수");
        assertThat(repository.find(gathering.id().value()).orElseThrow().cancelReason())
                .isEqualTo(CancelReason.STUDIO_CLOSED);
    }

    @Test
    void administratorCanEndALivePublicStudioGathering() throws Exception {
        var now = clock.instant().truncatedTo(ChronoUnit.MINUTES).atZone(StudioEventSchedule.KST);
        var gathering = service.create(
                admin.id(),
                "public-2",
                true,
                new StudioEventCommand(
                        "공개 작업실 공연",
                        StudioEventKind.PERFORMANCE,
                        "",
                        now.toLocalDate(),
                        now.toLocalTime().toString().substring(0, 5),
                        now.plusHours(1).toLocalTime().toString().substring(0, 5),
                        false,
                        UUID.randomUUID()));
        code(
                http.send(
                        "POST",
                        "/api/admin/gatherings/" + gathering.id() + "/cancel",
                        admin.cookie(),
                        "{\"version\":0}",
                        true),
                409,
                "GTH-011");
        var ended = http.send(
                "POST", "/api/admin/gatherings/" + gathering.id() + "/end", admin.cookie(), "{\"version\":0}", true);
        assertThat(ended.statusCode()).as(ended.body()).isEqualTo(200);
        assertThat(tree(ended).path("state").asText()).isEqualTo("ENDED");
    }

    @Test
    void purgeUsesNinetyDayPredicateAndRegisteredDailyJob() {
        assertThat(scheduled.getScheduledTasks())
                .anyMatch(task -> task.getTask().getRunnable().toString().contains("StudioEventCleanup.purge"));
        var g = future();
        var old = Timestamp.from(clock.instant().minus(Duration.ofDays(91)));
        jdbc.update(
                "update loft.studio_event set cancelled_at=?,cancel_reason='OWNER' where id=?", old, g.id().value());
        assertThat(retention.purge()).isEqualTo(1);
        assertThat(repository.find(g.id().value())).isEmpty();
    }

    @Test
    void commitPushesToUnjoinedTabsRollbackDoesNot() throws Exception {
        var tab = socket(other, false);
        var g = future();
        ((StudioEventClock) clock).set(clock.instant().plusSeconds(1));
        pusher.flush();
        var pushed = tab.next(ServerMessage::hasGatheringsChanged);
        assertThat(pushed.getSeq()).isZero();
        assertThat(pushed.getGatheringsChanged().getRevision()).isPositive();
        new TransactionTemplate(manager).executeWithoutResult(s -> {
            repository.lock(studio);
            repository.save(
                    repository.find(g.id().value()).orElseThrow().cancel(CancelReason.OWNER, 0, clock.instant()));
            changes.changed();
            s.setRollbackOnly();
        });
        assertThat(repository.find(g.id().value()).orElseThrow().cancelledAt()).isNull();
        ((StudioEventClock) clock).set(clock.instant().plusSeconds(1));
        pusher.flush();
        tab.assertNothing(ServerMessage::hasGatheringsChanged, 100);
    }

    @Test
    void visitHappyLockedRefusalAndUnknownGathering() throws Exception {
        var g = live();
        var guest = socket(other, true);
        guest.send(ClientMessage.newBuilder()
                .setVisitGatheringStudio(VisitGatheringStudio.newBuilder().setGatheringId(g.id().value()))
                .build());
        var entered = guest.next(m -> m.hasStudioEntered() || m.hasError());
        assertThat(entered.hasStudioEntered()).as(entered.toString()).isTrue();
        guest.send(ClientMessage.newBuilder()
                .setLeaveStudio(LeaveStudio.getDefaultInstance())
                .build());
        guest.next(ServerMessage::hasStudioExited);
        allocation.lock(new MemberId(owner.id().toString()), "secret");
        reload();
        guest.send(ClientMessage.newBuilder()
                .setVisitGatheringStudio(VisitGatheringStudio.newBuilder().setGatheringId(g.id().value()))
                .build());
        assertThat(guest.next(ServerMessage::hasError).getError().getCode()).isEqualTo("STU-002");
        guest.send(ClientMessage.newBuilder()
                .setVisitGatheringStudio(VisitGatheringStudio.newBuilder().setGatheringId("missing"))
                .build());
        assertThat(guest.next(ServerMessage::hasError).getError().getCode()).isEqualTo("GTH-016");
    }
}
