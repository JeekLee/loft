package com.jeeklee.loft.social;

import static com.jeeklee.loft.social.BlockItSupport.assertCode;
import static com.jeeklee.loft.social.BlockItSupport.assertRetryAfterWithin;
import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jeeklee.loft.identity.application.repository.UserRepository;
import com.jeeklee.loft.social.BlockItSupport.Login;
import com.jeeklee.loft.social.application.service.BlockService;
import com.jeeklee.loft.support.IntegrationTest;
import com.jeeklee.loft.support.LoftHttp;
import java.net.http.HttpResponse;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

/**
 * {@code /api/me/blocks} over real HTTP, PostgreSQL and the security chain (dev login, {@code e2e} profile; same
 * context as {@code MeApiIT}).
 */
@IntegrationTest
@ActiveProfiles("e2e")
@TestPropertySource(properties = "loft.identity.admin-bootstrap.email=owner@example.com")
class BlockApiIT {

    private static final ObjectMapper JSON = new ObjectMapper();

    @LocalServerPort
    int port;

    @Autowired
    UserRepository users;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    BlockService blocks;

    @Autowired
    com.jeeklee.loft.social.application.repository.SocialRepository social;

    @Autowired
    org.springframework.transaction.PlatformTransactionManager transactions;

    LoftHttp http;
    BlockItSupport support;

    @BeforeEach
    void client() {
        http = new LoftHttp(port);
        support = new BlockItSupport(http, users);
    }

    @Test
    void anonymousCallsAre401() {
        String someone = UUID.randomUUID().toString();
        assertCode(http.get("/api/me/blocks", null), 401, "COM-401");
        assertCode(http.send("PUT", "/api/me/blocks/" + someone, null, null, true), 401, "COM-401");
        assertCode(http.send("DELETE", "/api/me/blocks/" + someone, null, null, true), 401, "COM-401");
    }

    @Test
    void needsOnboardingAndTheCsrfHeader() {
        Login bob = support.login("bob@example.com", "Bobby");
        Login fresh = support.login("fresh@example.com", null);
        assertCode(http.get("/api/me/blocks", fresh.session()), 403, "SEC-001");
        assertCode(http.send("PUT", "/api/me/blocks/" + bob.id(), fresh.session(), null, true), 403, "SEC-001");

        Login alice = support.login("alice@example.com", "Alice");
        assertCode(http.send("PUT", "/api/me/blocks/" + bob.id(), alice.session(), null, false), 403, "COM-403");
        assertCode(http.send("DELETE", "/api/me/blocks/" + bob.id(), alice.session(), null, false), 403, "COM-403");
        assertThat(blockRows()).isZero();
    }

    @Test
    void addListRemoveAreIdempotent() throws Exception {
        Login alice = support.login("alice@example.com", "Alice");
        Login bob = support.login("bob@example.com", "Bobby");
        Login carol = support.login("carol@example.com", "Carol");

        assertThat(put(alice, bob.id()).statusCode()).isEqualTo(204);
        assertThat(put(alice, bob.id()).statusCode()).isEqualTo(204);
        assertThat(put(alice, carol.id()).statusCode()).isEqualTo(204);
        assertThat(blockRows()).isEqualTo(2);

        HttpResponse<String> list = http.get("/api/me/blocks", alice.session());
        assertThat(list.statusCode()).isEqualTo(200);
        JsonNode rows = JSON.readTree(list.body());
        assertThat(rows.isArray()).isTrue();
        assertThat(rows).hasSize(2);
        JsonNode newest = rows.get(0);
        assertThat(fieldNames(newest)).containsExactlyInAnyOrder("userId", "name", "tag", "blockedAt");
        assertThat(newest.get("userId").asText()).isEqualTo(carol.id());
        assertThat(newest.get("name").asText()).isEqualTo("Carol");
        assertThat(newest.get("tag").asText()).matches("[0-9]{4}");
        assertThat(Instant.parse(newest.get("blockedAt").asText())).isNotNull();
        assertThat(rows.get(1).get("userId").asText()).isEqualTo(bob.id());
        // Someone else's list is their own.
        assertThat(http.get("/api/me/blocks", bob.session()).body()).isEqualTo("[]");

        assertThat(delete(alice, bob.id()).statusCode()).isEqualTo(204);
        assertThat(delete(alice, bob.id()).statusCode()).isEqualTo(204);
        assertThat(delete(alice, UUID.randomUUID().toString()).statusCode()).isEqualTo(204);
        assertThat(JSON.readTree(http.get("/api/me/blocks", alice.session()).body()))
                .hasSize(1);
    }

    @Test
    void rolledBackBlockRestoresFriendshipAndRequests() {
        Login alice = support.login("alice@example.com", "Alice");
        Login bob = support.login("bob@example.com", "Bobby");
        var a = com.jeeklee.loft.social.domain.model.common.UserId.of(alice.id());
        var b = com.jeeklee.loft.social.domain.model.common.UserId.of(bob.id());
        var tx = new org.springframework.transaction.support.TransactionTemplate(transactions);
        tx.executeWithoutResult(status -> {
            social.lock();
            social.befriend(a, b, Instant.parse("2026-01-01T00:00:00Z"));
            social.request(new com.jeeklee.loft.social.domain.model.request.FriendRequest(
                    a,
                    b,
                    com.jeeklee.loft.social.domain.model.request.FriendRequest.Status.PENDING,
                    Instant.parse("2026-01-01T00:00:00Z")));
        });
        tx.executeWithoutResult(status -> {
            blocks.block(a, b);
            assertThat(social.friends(a)).isEmpty();
            assertThat(social.requests(a)).isEmpty();
            assertThat(blockRows()).isEqualTo(1);
            status.setRollbackOnly();
        });
        assertThat(blockRows()).isZero();
        assertThat(social.friends(a)).containsExactly(b);
        assertThat(social.requests(a)).hasSize(1);
    }

    @Test
    void uppercaseTargetIdsAreAcceptedAndNormalized() throws Exception {
        Login alice = support.login("alice@example.com", "Alice");
        Login bob = support.login("bob@example.com", "Bobby");
        String uppercase = bob.id().toUpperCase(java.util.Locale.ROOT);
        assertThat(put(alice, uppercase).statusCode()).isEqualTo(204);
        assertThat(JSON.readTree(http.get("/api/me/blocks", alice.session()).body())
                        .get(0)
                        .get("userId")
                        .asText())
                .isEqualTo(bob.id());
        assertThat(delete(alice, uppercase).statusCode()).isEqualTo(204);
        assertThat(blockRows()).isZero();
    }

    @Test
    void errorCodes() {
        Login alice = support.login("alice@example.com", "Alice");

        assertCode(put(alice, alice.id()), 400, "MOD-001");
        assertCode(delete(alice, alice.id()), 400, "MOD-001");
        assertCode(put(alice, UUID.randomUUID().toString()), 404, "MOD-002");
        assertCode(put(alice, "not-a-uuid"), 400, "COM-400");
        assertCode(delete(alice, "not-a-uuid"), 400, "COM-400");
    }

    @Test
    void theTwoHundredAndFirstBlockIs409() {
        Login alice = support.login("alice@example.com", "Alice");
        Login bob = support.login("bob@example.com", "Bobby");
        seedBlocks(alice.id(), 200);

        assertCode(put(alice, bob.id()), 409, "MOD-003");
        assertThat(blockRows()).isEqualTo(200);
    }

    @Test
    void concurrentAddsByOneBlockerNeverPassTheCap() throws Exception {
        Login alice = support.login("alice@example.com", "Alice");
        List<String> targets = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            targets.add(
                    support.login("target" + i + "@example.com", "Target" + i).id());
        }
        seedBlocks(alice.id(), 199);

        CountDownLatch start = new CountDownLatch(1);
        List<Integer> statuses = new ArrayList<>();
        try (ExecutorService pool = Executors.newFixedThreadPool(targets.size())) {
            List<Future<Integer>> futures = new ArrayList<>();
            for (String target : targets) {
                futures.add(pool.submit(() -> {
                    start.await();
                    return put(alice, target).statusCode();
                }));
            }
            start.countDown();
            for (Future<Integer> future : futures) {
                statuses.add(future.get());
            }
        }

        assertThat(statuses).filteredOn(s -> s == 204).hasSize(1);
        assertThat(statuses).filteredOn(s -> s == 409).hasSize(targets.size() - 1);
        assertThat(blockRows()).isEqualTo(200);
    }

    @Test
    void addAndRemoveShareTwentyCallsAMinute() {
        Login alice = support.login("alice@example.com", "Alice");
        Login bob = support.login("bob@example.com", "Bobby");

        for (int i = 0; i < 10; i++) {
            assertThat(put(alice, bob.id()).statusCode()).isEqualTo(204);
            assertThat(delete(alice, bob.id()).statusCode()).isEqualTo(204);
        }
        assertRetryAfterWithin(put(alice, bob.id()), 60);
        assertRetryAfterWithin(delete(alice, bob.id()), 60);
        // Reading the list is not limited, and another user has their own budget.
        assertThat(http.get("/api/me/blocks", alice.session()).statusCode()).isEqualTo(200);
        assertThat(put(bob, alice.id()).statusCode()).isEqualTo(204);
    }

    @Test
    void deletingAnAccountDropsItsBlocksBothWays() {
        Login alice = support.login("alice@example.com", "Alice");
        Login bob = support.login("bob@example.com", "Bobby");
        Login carol = support.login("carol@example.com", "Carol");
        put(alice, bob.id());
        put(carol, alice.id());
        put(bob, carol.id());

        assertThat(http.send("DELETE", "/api/me", alice.session(), null, true).statusCode())
                .isEqualTo(204);

        assertThat(jdbc.queryForList(
                        "select blocker_id::text || '>' || blocked_id::text from loft.blocks", String.class))
                .containsExactly(bob.id() + ">" + carol.id());
    }

    private HttpResponse<String> put(Login who, String target) {
        return http.send("PUT", "/api/me/blocks/" + target, who.session(), null, true);
    }

    private HttpResponse<String> delete(Login who, String target) {
        return http.send("DELETE", "/api/me/blocks/" + target, who.session(), null, true);
    }

    private int blockRows() {
        Integer count = jdbc.queryForObject("select count(*) from loft.blocks", Integer.class);
        return count == null ? 0 : count;
    }

    /** {@code count} blocks of {@code blocker} against ids no account has (the cap counts rows, not people). */
    private void seedBlocks(String blocker, int count) {
        Timestamp at = Timestamp.from(Instant.parse("2026-01-01T00:00:00Z"));
        List<Object[]> rows = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            rows.add(new Object[] {UUID.fromString(blocker), UUID.randomUUID(), at});
        }
        jdbc.batchUpdate("insert into loft.blocks (blocker_id, blocked_id, created_at) values (?, ?, ?)", rows);
    }

    private static List<String> fieldNames(JsonNode node) {
        List<String> names = new ArrayList<>();
        node.fieldNames().forEachRemaining(names::add);
        return names;
    }
}
