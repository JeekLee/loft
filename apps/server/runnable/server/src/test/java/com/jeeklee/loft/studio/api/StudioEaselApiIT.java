package com.jeeklee.loft.studio.api;

import static org.assertj.core.api.Assertions.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jeeklee.loft.support.*;
import java.time.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.*;

@IntegrationTest
@ActiveProfiles("e2e")
@TestPropertySource(properties = "loft.identity.admin-bootstrap.email=owner@example.com")
class StudioEaselApiIT {
    @LocalServerPort
    int port;

    @Autowired
    com.jeeklee.loft.studio.application.service.StudioAllocationService allocation;

    @Autowired
    com.jeeklee.loft.studio.application.service.StudioQueries queries;

    @org.springframework.test.context.bean.override.convention.TestBean(methodName = "easelClock")
    Clock clock;

    static Clock easelClock() {
        return new EaselClock();
    }

    static final class EaselClock extends Clock {
        private volatile Instant value = at(0, 12, 0);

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
            return Clock.fixed(value, zone);
        }
    }

    private static final LocalDate TODAY = LocalDate.now(ZoneOffset.UTC);

    private static Instant at(int days, int hour, int second) {
        return TODAY.plusDays(days).atTime(hour, 0, second).toInstant(ZoneOffset.UTC);
    }

    final ObjectMapper json = new ObjectMapper();

    @Test
    void allocatedDoorIsReadableByAnyMemberWithVisitorOrderAndExpiry() throws Exception {
        var http = new LoftHttp(port);
        String admin = http.devLogin("owner@example.com", "사장님");
        String owner = http.devLogin("easel-owner@example.com", "이젤주인");
        String outsider = http.devLogin("easel-reader@example.com", "독자");
        String id = StudioDesignApiIT.allocate(http, admin, owner);
        String path = "/api/studios/" + id + "/easel";
        assertThat(http.get(path, null).statusCode()).isEqualTo(401);
        var initial = http.get(path, outsider);
        assertThat(initial.statusCode()).isEqualTo(200);
        var body = json.readTree(initial.body());
        assertThat(body.path("serverNow").asText()).isEqualTo(clock.instant().toString());
        assertThat(body.get("intro").isNull()).isTrue();
        assertThat(body.path("owner").path("displayName").asText()).isEqualTo("이젤주인");
        assertThat(body.path("announcements").size()).isZero();
        assertThat(body.get("nextChangeAt").isNull()).isTrue();
        assertThat(http.get("/api/studios/" + id + "/announcements", outsider).statusCode())
                .isEqualTo(403);
        for (boolean pinned : new boolean[] {false, true}) {
            assertThat(http.send(
                                    "POST",
                                    "/api/me/studio/announcements",
                                    owner,
                                    "{\"title\":\"공지\",\"body\":\"내용\",\"startDate\":\"" + TODAY + "\",\"endDate\":\""
                                            + TODAY + "\",\"pinned\":" + pinned + "}",
                                    true)
                            .statusCode())
                    .isEqualTo(201);
        }
        var notices = json.readTree(
                http.get("/api/studios/" + id + "/announcements", owner).body());
        var easel = json.readTree(http.get(path, outsider).body());
        assertThat(easel.get("announcements")).isEqualTo(notices.get("items"));
        assertThat(easel.get("announcements").get(0).get("pinned").asBoolean()).isTrue();
        assertThat(easel.get("nextChangeAt")).isEqualTo(notices.get("nextChangeAt"));
        assertThat(easel.get("nextChangeAt").asText()).isEqualTo(at(0, 15, 0).toString());
        ((EaselClock) clock).set(at(0, 15, 1));
        owner = http.refresh(owner);
        outsider = http.refresh(outsider);
        var expired = json.readTree(http.get(path, outsider).body());
        assertThat(expired.path("serverNow").asText()).isEqualTo(clock.instant().toString());
        assertThat(expired.path("announcements").size()).isZero();
        assertThat(expired.get("nextChangeAt").isNull()).isTrue();
        assertThat(http.send(
                                "POST",
                                "/api/me/studio/announcements",
                                owner,
                                "{\"title\":\"예정 공지\",\"body\":\"미래 내용\",\"startDate\":\"" + TODAY.plusDays(2)
                                        + "\",\"endDate\":null,\"pinned\":false}",
                                true)
                        .statusCode())
                .isEqualTo(201);
        var future = json.readTree(http.get(path, outsider).body());
        assertThat(future.path("announcements").size()).isZero();
        assertThat(future.path("nextChangeAt").asText()).isEqualTo(at(1, 15, 0).toString());
        ((EaselClock) clock).set(at(1, 15, 1));
        outsider = http.refresh(outsider);
        var started = json.readTree(http.get(path, outsider).body());
        assertThat(started.path("serverNow").asText()).isEqualTo(clock.instant().toString());
        assertThat(started.path("announcements").get(0).get("title").asText()).isEqualTo("예정 공지");
        assertThat(started.get("nextChangeAt").isNull()).isTrue();
        for (String missing : new String[] {"public-1", "unknown"})
            assertThat(http.get("/api/studios/" + missing + "/easel", outsider).statusCode())
                    .isEqualTo(404);
        var studio = queries.active(new com.jeeklee.loft.studio.domain.model.studio.StudioId(id))
                .orElseThrow();
        allocation.returnStudio(java.util.Objects.requireNonNull(studio.ownerId()));
        assertThat(http.get(path, outsider).statusCode()).isEqualTo(404);
    }
}
