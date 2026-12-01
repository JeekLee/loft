package com.jeeklee.loft.social.api;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.fasterxml.jackson.databind.*;
import com.jeeklee.loft.identity.application.repository.UserRepository;
import com.jeeklee.loft.social.application.port.*;
import com.jeeklee.loft.social.application.service.SocialService;
import com.jeeklee.loft.social.domain.model.common.UserId;
import com.jeeklee.loft.support.*;
import java.net.http.HttpResponse;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@IntegrationTest
@ActiveProfiles("e2e")
@Import(FriendsApiIT.FixedTime.class)
class FriendsApiIT {
    @TestConfiguration
    static class FixedTime {
        @Bean
        @Primary
        Clock fixedSocialTime() {
            return Clock.fixed(Instant.now(), ZoneOffset.UTC);
        }
    }

    @LocalServerPort
    int port;

    @Autowired
    UserRepository users;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    SocialService social;

    @Autowired
    PlatformTransactionManager transactions;

    @MockitoBean(extraInterfaces = MessagePusher.class)
    FriendNotifier notifier;

    @MockitoBean
    FriendPresence presence;

    LoftHttp http;
    String a, b, aid, bid;
    static final ObjectMapper JSON = new ObjectMapper();

    @BeforeEach
    void setup() {
        http = new LoftHttp(port);
        a = http.devLogin("social-a@example.com", "친구가");
        b = http.devLogin("social-b@example.com", "친구나");
        aid = id("social-a");
        bid = id("social-b");
        when(presence.locate(anySet())).thenAnswer(call -> {
            Map<UserId, FriendPresence.Presence> map = new HashMap<>();
            for (UserId id : call.<Set<UserId>>getArgument(0)) map.put(id, FriendPresence.Presence.offline());
            return map;
        });
        clearInvocations(notifier);
    }

    String id(String email) {
        return users.findByGoogleSubject("dev:" + email + "@example.com")
                .orElseThrow()
                .id()
                .value();
    }

    HttpResponse<String> send(String who, String method, String path, String body) {
        return http.send(method, path, who, body, true);
    }

    HttpResponse<String> request(String who, String other) {
        return send(who, "POST", "/api/friends/requests", "{\"userId\":\"" + other + "\"}");
    }

    JsonNode tree(HttpResponse<String> r) {
        try {
            return JSON.readTree(r.body());
        } catch (Exception e) {
            throw new IllegalStateException(r.body(), e);
        }
    }

    JsonNode list(String who) {
        var r = http.get("/api/friends", who);
        assertThat(r.statusCode()).as(r.body()).isEqualTo(200);
        return tree(r);
    }

    void code(HttpResponse<String> r, int status, String code) {
        assertThat(r.statusCode()).as(r.body()).isEqualTo(status);
        assertThat(tree(r).path("code").asText()).isEqualTo(code);
    }

    void friends() {
        assertThat(request(a, bid).statusCode()).isEqualTo(201);
        assertThat(request(b, aid).body()).contains("FRIENDS");
    }

    @Test
    void malformedHandlesKeepSocialErrorCodeAndMessage() {
        for (String handle : List.of("bad", "name#123", "name#abcd", "name#1234#5678", "admin#1234")) {
            var response = send(a, "POST", "/api/friends/requests", "{\"handle\":\"" + handle + "\"}");
            code(response, 400, "SOC-001");
            assertThat(tree(response).path("message").asText()).isEqualTo("닉네임#태그 형식이 올바르지 않아요");
        }
    }

    @Test
    void mutualIgnoresToggleAndUnfriendRemovesBothSides() {
        assertThat(list(a).path("acceptsRequests").asBoolean()).isTrue();
        send(b, "PUT", "/api/me/friend-settings", "{\"acceptsRequests\":false}");
        code(request(a, bid), 403, "SOC-003");
        assertThat(request(b, aid).statusCode()).isEqualTo(201);
        send(b, "PUT", "/api/me/friend-settings", "{\"acceptsRequests\":false}");
        assertThat(request(a, bid).body()).contains("FRIENDS");
        assertThat(list(a).path("friends")).hasSize(1);
        assertThat(list(b).path("friends")).hasSize(1);
        assertThat(list(a).at("/friends/0/presence/status").asText()).isEqualTo("OFFLINE");
        assertThat(list(a).at("/friends/0/presence/floor").isNull()).isTrue();
        assertThat(send(a, "DELETE", "/api/friends/" + bid, null).statusCode()).isEqualTo(204);
        assertThat(list(a).path("friends")).isEmpty();
        assertThat(list(b).path("friends")).isEmpty();
    }

    @Test
    void declineIsInvisibleAndRepeatIsIdempotentThenDeclinerCanMutual() {
        request(a, bid);
        JsonNode before = list(a);
        clearInvocations(notifier);
        assertThat(send(b, "POST", "/api/friends/requests/" + aid + "/decline", null)
                        .statusCode())
                .isEqualTo(204);
        assertThat(list(a)).isEqualTo(before);
        assertThat(list(b).path("received")).isEmpty();
        verify(notifier).changed(Set.of(UserId.of(bid)), FriendNotifier.Kind.DECLINED);
        verifyNoMoreInteractions(notifier);
        assertThat(request(a, bid).statusCode()).isEqualTo(200);
        assertThat(list(a)).isEqualTo(before);
        assertThat(request(b, aid).body()).contains("FRIENDS");
        assertThat(list(a).path("sent")).isEmpty();
        assertThat(list(b).path("sent")).isEmpty();
    }

    @Test
    void acceptCancelAndErrors() {
        code(send(a, "POST", "/api/friends/requests", "{\"handle\":\"bad\"}"), 400, "SOC-001");
        code(request(a, aid), 400, "SOC-004");
        request(a, bid);
        assertThat(send(b, "POST", "/api/friends/requests/" + aid + "/accept", null)
                        .statusCode())
                .isEqualTo(200);
        code(request(a, bid), 409, "SOC-005");
        send(a, "DELETE", "/api/friends/" + bid, null);
        request(a, bid);
        assertThat(send(a, "DELETE", "/api/friends/requests/" + bid, null).statusCode())
                .isEqualTo(204);
        assertThat(list(b).path("received")).isEmpty();
        code(send(b, "POST", "/api/friends/requests/" + aid + "/accept", null), 404, "SOC-009");
    }

    @Test
    void blockCleansFriendshipAndRequestsWithIdenticalMissingBody() {
        friends();
        assertThat(send(a, "PUT", "/api/me/blocks/" + bid, null).statusCode()).isEqualTo(204);
        assertThat(list(a).path("friends")).isEmpty();
        assertThat(list(b).path("friends")).isEmpty();
        String missing = UUID.randomUUID().toString();
        var expected = request(a, missing);
        code(expected, 404, "SOC-002");
        assertThat(request(a, bid).body()).isEqualTo(expected.body());
        assertThat(request(b, aid).body()).isEqualTo(expected.body());
        var u = users.findByGoogleSubject("dev:social-b@example.com")
                .orElseThrow()
                .nicknameIfSet()
                .orElseThrow();
        assertThat(send(a, "POST", "/api/friends/requests", "{\"handle\":\"" + u.display() + "\"}")
                        .body())
                .isEqualTo(expected.body());
        send(a, "DELETE", "/api/me/blocks/" + bid, null);
        request(b, aid);
        send(a, "PUT", "/api/me/blocks/" + bid, null);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM loft.social_friend_requests", Integer.class))
                .isZero();
    }

    @Test
    void accountDeletionRemovesEverySocialRow() {
        friends();
        send(b, "PUT", "/api/me/friend-settings", "{\"acceptsRequests\":false}");
        assertThat(send(b, "DELETE", "/api/me", null).statusCode()).isEqualTo(204);
        assertThat(list(a).path("friends")).isEmpty();
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM loft.social_settings WHERE user_id=?::uuid", Integer.class, bid))
                .isZero();
    }

    @Test
    void requestsAreAlsoRemovedOnDeletion() {
        request(a, bid);
        send(b, "DELETE", "/api/me", null);
        assertThat(list(a).path("sent")).isEmpty();
    }

    @Test
    void friendLimitsCheckBothSidesAndOutgoingIncludesDeclined() {
        for (int i = 0; i < 200; i++)
            jdbc.update(
                    "INSERT INTO loft.social_friendships VALUES (LEAST(?::uuid,?::uuid),GREATEST(?::uuid,?::uuid),now())",
                    bid,
                    new UUID(0, i + 1),
                    bid,
                    new UUID(0, i + 1));
        code(request(a, bid), 409, "SOC-006");
        jdbc.update("DELETE FROM loft.social_friendships");
        for (int i = 0; i < 50; i++)
            jdbc.update(
                    "INSERT INTO loft.social_friend_requests VALUES (?::uuid,?,'DECLINED',now())",
                    aid,
                    new UUID(0, i + 1));
        code(request(a, bid), 409, "SOC-007");
    }

    @Test
    void creationRateLimitDoesNotChargeRepeatsOrCancelReset() {
        for (int i = 0; i < 30; i++) {
            assertThat(request(a, bid).statusCode()).isEqualTo(201);
            assertThat(request(a, bid).statusCode()).isEqualTo(200);
            send(a, "DELETE", "/api/friends/requests/" + bid, null);
        }
        code(request(a, bid), 429, "SOC-008");
    }

    @Test
    void presenceIsCoalescedButFriendDataIsFresh() {
        friends();
        list(a);
        list(a);
        verify(presence, times(1)).locate(Set.of(UserId.of(bid)));
        send(a, "DELETE", "/api/friends/" + bid, null);
        assertThat(list(a).path("friends")).isEmpty();
        verifyNoMoreInteractions(presence);
    }

    @Test
    void blockCleanupRollsBackWithBlockingTransaction() {
        friends();
        clearInvocations(notifier);
        new TransactionTemplate(transactions).executeWithoutResult(tx -> {
            social.blocked(UserId.of(aid), UserId.of(bid));
            tx.setRollbackOnly();
        });
        assertThat(list(a).path("friends")).hasSize(1);
        verifyNoInteractions(notifier);
    }

    @Test
    void concurrentCrossedRequestsBecomeOneFriendship() throws Exception {
        try (var executor = java.util.concurrent.Executors.newVirtualThreadPerTaskExecutor()) {
            var first = executor.submit(() -> request(a, bid));
            var second = executor.submit(() -> request(b, aid));
            assertThat(first.get().statusCode()).isEqualTo(201);
            assertThat(second.get().statusCode()).isEqualTo(201);
        }
        assertThat(jdbc.queryForObject("SELECT count(*) FROM loft.social_friendships", Integer.class))
                .isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM loft.social_friend_requests", Integer.class))
                .isZero();
    }

    @Test
    void exactHandleUsesIdentityNormalization() {
        var nickname = users.findByGoogleSubject("dev:social-b@example.com")
                .orElseThrow()
                .nicknameIfSet()
                .orElseThrow();
        var r = send(
                a,
                "POST",
                "/api/friends/requests",
                "{\"handle\":\"  " + nickname.name().value() + "  #"
                        + nickname.tag().value() + "\"}");
        assertThat(r.statusCode()).as(r.body()).isEqualTo(201);
        assertThat(list(b).path("received")).hasSize(1);
    }

    @Test
    void visitRefusalsAreTyped() {
        assertThat(social.studioToVisit(UserId.of(aid), UserId.of(bid)))
                .isEqualTo(new FriendVisits.Refused(FriendVisits.Refusal.NOT_FRIEND));
        friends();
        assertThat(social.studioToVisit(UserId.of(aid), UserId.of(bid)))
                .isEqualTo(new FriendVisits.Refused(FriendVisits.Refusal.NO_STUDIO));
    }
}
