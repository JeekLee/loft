package com.jeeklee.loft.studio.api;

import static com.jeeklee.loft.studio.api.StudioApiIT.assertCode;
import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.support.*;
import com.jeeklee.loft.world.application.port.StudioDirectory;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.*;

@IntegrationTest
@ActiveProfiles("e2e")
@TestPropertySource(
        properties = {
            "loft.identity.admin-bootstrap.email=owner@example.com",
            "loft.features.studio-designs=false",
            "loft.features.studio-notices=false"
        })
class StudioAnnouncementDisabledIT {
    @LocalServerPort
    int port;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    StudioDirectory directory;

    @Test
    void everyRouteIs404AndDirectoryRevisionIsZeroEvenWithStoredRevision() throws Exception {
        var http = new LoftHttp(port);
        String admin = http.devLogin("owner@example.com", "사장님");
        String owner = http.devLogin("announcement-disabled@example.com", "주인");
        String studio = StudioDesignApiIT.allocate(http, admin, owner);
        jdbc.update("update loft.studio set announcements_revision=99 where id=? or id='public-1'", studio);
        String id = UUID.randomUUID().toString();
        for (String base : List.of("/api/me/studio/announcements", "/api/admin/studios/public-1/announcements")) {
            assertCode(http.get(base, admin), 404, "COM-404");
            assertCode(http.send("POST", base, admin, StudioAnnouncementApiIT.payload(false), true), 404, "COM-404");
            assertCode(http.send("PUT", base + "/" + id, admin, "{}", true), 404, "COM-404");
            assertCode(
                    http.send("POST", base + "/" + id + "/take-down", admin, "{\"version\":0}", true), 404, "COM-404");
        }
        assertCode(http.get("/api/admin/studio-announcements", admin), 404, "COM-404");
        assertCode(http.get("/api/studios/" + studio + "/announcements", owner), 404, "COM-404");
        assertThat(directory.find(studio).orElseThrow().info().announcementsRevision())
                .isZero();
        assertThat(directory.find("public-1").orElseThrow().info().announcementsRevision())
                .isZero();
        assertThat(jdbc.queryForObject("select count(*) from loft.studio_announcement", Integer.class))
                .isZero();
        jdbc.update(
                "insert into loft.studio_announcement (id,studio_id,title,body,starts_at,pinned,version,created_at,updated_at) values (?::uuid,?,'old','',current_timestamp,false,0,current_timestamp,current_timestamp)",
                UUID.randomUUID().toString(),
                studio);
        for (var row : new com.fasterxml.jackson.databind.ObjectMapper()
                .readTree(http.get("/api/admin/studios", admin).body())) {
            assertThat(row.get("announcementCount").asLong()).isZero();
        }
        assertThat(http.send("POST", "/api/me/studio/return", owner, null, true).statusCode())
                .isEqualTo(204);
        assertThat(jdbc.queryForObject("select count(*) from loft.studio_announcement", Integer.class))
                .isZero();
        assertThat(jdbc.queryForObject("select announcements_revision from loft.studio where id=?", Long.class, studio))
                .isEqualTo(99);
    }
}
