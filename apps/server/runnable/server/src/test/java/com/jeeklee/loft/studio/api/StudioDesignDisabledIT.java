package com.jeeklee.loft.studio.api;

import static com.jeeklee.loft.studio.api.StudioApiIT.assertCode;
import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.support.IntegrationTest;
import com.jeeklee.loft.support.LoftHttp;
import com.jeeklee.loft.world.application.port.StudioDirectory;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

@IntegrationTest
@ActiveProfiles("e2e")
@TestPropertySource(
        properties = {
            "loft.identity.admin-bootstrap.email=owner@example.com",
            "loft.features.studio-designs=false",
            "loft.features.studio-notices=false"
        })
class StudioDesignDisabledIT {
    @LocalServerPort
    int port;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    StudioDirectory directory;

    @Test
    void offHidesDesignRoutesAndProjectsDefaultWithoutOverwritingStoredDesign() throws Exception {
        LoftHttp http = new LoftHttp(port);
        String admin = http.devLogin("owner@example.com", "사장님");
        String owner = http.devLogin("disabled-design@example.com", "주인");
        String id = StudioDesignApiIT.allocate(http, admin, owner);
        jdbc.update("update loft.studio set design='VINYL' where id=? or id='public-1'", id);
        assertCode(http.send("PUT", "/api/me/studio/design", owner, "{\"design\":\"live\"}", true), 404, "COM-404");
        assertCode(
                http.send("PUT", "/api/admin/studios/public-1/design", admin, "{\"design\":\"live\"}", true),
                404,
                "COM-404");
        assertThat(http.get("/api/me/studio", owner).body()).contains("\"design\":\"default\"");
        assertThat(http.get("/api/studios/" + id, owner).body()).contains("\"design\":\"default\"");
        assertThat(http.get("/api/admin/studios", admin).body())
                .contains("\"design\":\"default\"")
                .doesNotContain("\"design\":\"vinyl\"");
        assertThat(http.send("PUT", "/api/me/studio/name", owner, "{\"name\":\"새이름\"}", true)
                        .body())
                .contains("\"design\":\"default\"");
        assertThat(http.send("PUT", "/api/me/studio/door-intro", owner, "{\"intro\":\"소개\"}", true)
                        .body())
                .contains("\"design\":\"default\"");
        assertThat(directory.find(id).orElseThrow().info().design()).isEqualTo("default");
        assertThat(directory.find("public-1").orElseThrow().info().design()).isEqualTo("default");
        assertThat(jdbc.queryForObject("select design from loft.studio where id=?", String.class, id))
                .isEqualTo("VINYL");
    }
}
