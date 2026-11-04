package dev.jeeklee.loft.identity.api;

import static org.assertj.core.api.Assertions.assertThat;

import dev.jeeklee.loft.identity.application.port.RandomPort;
import dev.jeeklee.loft.support.IntegrationTest;
import dev.jeeklee.loft.support.LoftHttp;
import java.net.http.HttpResponse;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.BrokenBarrierException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

/**
 * Review Focus 3 under forced contention, over HTTP: 20 users rename to the same name, every one of them reads
 * the taken tags before anyone saves (a barrier on the first tag draw), and every draw is the same tag. So 19
 * saves hit {@code users_nickname_uk} and go through the retry; second clashes surface as 409 {@code COM-409}.
 * The database must never hold a duplicate (key, tag), and no response may be anything but 200 or 409 COM-409.
 * The plain, low-contention variant (all 200) is {@code MeApiIT#twentyParallelRenamesToTheSameNameGetDistinctTags}.
 */
@IntegrationTest
@ActiveProfiles("e2e")
@Import(NicknameContentionIT.SameTagForEveryone.class)
class NicknameContentionIT {

    static final int USERS = 20;
    static final int SAME_TAG = 7;
    private static final Pattern TAG = Pattern.compile("\"tag\":\"([0-9]{4})\"");

    @LocalServerPort
    int port;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    SameTagRandom random;

    LoftHttp http;

    @BeforeEach
    void client() {
        http = new LoftHttp(port);
        random.reset();
    }

    @Test
    void sameNameSameTagAtOnceNeverDuplicatesAndNeverFails() throws Exception {
        List<String> sessions = new ArrayList<>();
        for (int i = 0; i < USERS; i++) {
            sessions.add(http.devLogin("contender" + i + "@example.com", null));
        }
        CountDownLatch start = new CountDownLatch(1);
        List<Future<HttpResponse<String>>> futures = new ArrayList<>();
        List<HttpResponse<String>> responses = new ArrayList<>();
        try (ExecutorService pool = Executors.newFixedThreadPool(USERS)) {
            for (String session : sessions) {
                futures.add(pool.submit(() -> {
                    start.await();
                    return http.send("PUT", "/api/me/nickname", session, "{\"name\":\"루나\"}", true);
                }));
            }
            start.countDown();
            for (Future<HttpResponse<String>> future : futures) {
                responses.add(future.get(60, TimeUnit.SECONDS));
            }
        }

        assertThat(random.barrierTripped())
                .as("all 20 read the taken tags before any save")
                .isTrue();
        assertThat(random.draws())
                .as("losers of the first round retried (each retry draws again)")
                .isGreaterThan(USERS);
        Set<String> okTags = new HashSet<>();
        for (HttpResponse<String> response : responses) {
            assertThat(response.statusCode()).as(response.body()).isIn(200, 409);
            if (response.statusCode() == 200) {
                Matcher tag = TAG.matcher(response.body());
                assertThat(tag.find()).isTrue();
                assertThat(okTags.add(tag.group(1)))
                        .as("tag handed out twice: %s", tag.group(1))
                        .isTrue();
            } else {
                assertThat(response.body()).contains("\"code\":\"COM-409\"");
            }
        }
        assertThat(okTags).as("the first save of the shared tag wins").contains("0007");
        Integer rows = jdbc.queryForObject("select count(*) from loft.users where nickname_key = '루나'", Integer.class);
        Integer distinct = jdbc.queryForObject(
                "select count(distinct nickname_tag) from loft.users where nickname_key = '루나'", Integer.class);
        assertThat(rows).as("no duplicate (key, tag) in the database").isEqualTo(distinct);
        assertThat(rows).as("every 200 is stored, every 409 is not").isEqualTo(okTags.size());
    }

    /**
     * Every tag draw returns {@value #SAME_TAG}; the first {@value #USERS} draws (one per request, made after its
     * taken-tag read) wait for each other, so all requests have read before any of them saves. Id bits stay random.
     */
    static final class SameTagRandom implements RandomPort {

        private final SecureRandom ids = new SecureRandom();
        private final AtomicInteger draws = new AtomicInteger();
        private volatile CyclicBarrier barrier = new CyclicBarrier(USERS);
        private volatile boolean tripped;

        void reset() {
            draws.set(0);
            barrier = new CyclicBarrier(USERS);
            tripped = false;
        }

        int draws() {
            return draws.get();
        }

        boolean barrierTripped() {
            return tripped;
        }

        @Override
        public int nextInt(int bound) {
            if (draws.incrementAndGet() <= USERS) {
                try {
                    barrier.await(20, TimeUnit.SECONDS);
                    tripped = true;
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } catch (BrokenBarrierException | TimeoutException e) {
                    // Fall through: the assertions on barrierTripped() report it.
                }
            }
            return SAME_TAG % bound;
        }

        @Override
        public long nextLong() {
            return ids.nextLong();
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class SameTagForEveryone {

        @Bean
        @Primary
        SameTagRandom sameTagRandom() {
            return new SameTagRandom();
        }
    }
}
