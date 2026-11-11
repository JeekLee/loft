package com.jeeklee.loft.studio.api;

import static com.jeeklee.loft.studio.api.StudioApiIT.assertCode;
import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jeeklee.loft.studio.application.event.StudioDesignChanged;
import com.jeeklee.loft.support.CommittedEventRecorder;
import com.jeeklee.loft.support.IntegrationTest;
import com.jeeklee.loft.support.LoftHttp;
import com.jeeklee.loft.world.application.port.StudioDirectory;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

@IntegrationTest
@ActiveProfiles("e2e")
@TestPropertySource(properties = "loft.identity.admin-bootstrap.email=owner@example.com")
class StudioDesignApiIT {
    @LocalServerPort
    int port;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    StudioDirectory directory;

    @Autowired
    CommittedEventRecorder events;

    @Test
    void ownerPermissionsPersistenceDirectoryNoOpAndRateLimit() throws Exception {
        LoftHttp http = new LoftHttp(port);
        String admin = http.devLogin("owner@example.com", "사장님");
        String owner = http.devLogin("design-owner@example.com", "디자인주인");
        String other = http.devLogin("design-other@example.com", "다른주인");
        String studio = allocate(http, admin, owner);
        assertThat(http.get("/api/me/studio", owner).body()).contains("\"design\":\"default\"");
        assertCode(put(http, null, "default"), 401, "COM-401");
        assertCode(put(http, other, "vinyl"), 403, "STU-012");
        assertCode(http.send("PUT", "/api/me/studio/design", owner, "{\"design\":\"vinyl\"}", false), 403, "COM-403");
        assertCode(put(http, owner, "INVALID"), 400, "STU-029");
        assertCode(http.send("PUT", "/api/me/studio/design", owner, "{}", true), 400, "STU-029");
        assertThat(put(http, owner, "default").statusCode()).isEqualTo(200);
        events.clear();
        assertThat(put(http, owner, "vinyl").body()).isEqualTo("{\"design\":\"vinyl\"}");
        assertThat(jdbc.queryForObject("select design from loft.studio where id=?", String.class, studio))
                .isEqualTo("VINYL");
        assertThat(directory.find(studio).orElseThrow().info().design()).isEqualTo("vinyl");
        assertThat(events.events().stream().filter(StudioDesignChanged.class::isInstance))
                .hasSize(1);
        assertThat(put(http, owner, "vinyl").statusCode()).isEqualTo(200);
        assertThat(events.events().stream().filter(StudioDesignChanged.class::isInstance))
                .hasSize(1);
        assertCode(put(http, owner, "live"), 429, "STU-031");
        assertThat(http.get("/api/me/studio", owner).body()).contains("\"design\":\"vinyl\"");
        assertThat(http.get("/api/studios/" + studio, other).body()).contains("\"design\":\"vinyl\"");
        assertThat(http.get("/api/admin/studios", admin).body()).contains("\"design\":\"vinyl\"");
        assertCode(
                http.send("PUT", "/api/admin/studios/" + studio + "/design", admin, "{\"design\":\"live\"}", true),
                409,
                "STU-030");
        // A second owner cannot use their own route to mutate this owner's allocation.
        String otherStudio = allocate(http, admin, other);
        assertThat(put(http, other, "recording").statusCode()).isEqualTo(200);
        assertThat(directory.find(studio).orElseThrow().info().design()).isEqualTo("vinyl");
        assertThat(directory.find(otherStudio).orElseThrow().info().design()).isEqualTo("recording");
        assertThat(http.send("POST", "/api/me/studio/return", owner, null, true).statusCode())
                .isEqualTo(204);
        assertThat(jdbc.queryForObject("select design from loft.studio where id=?", String.class, studio))
                .isEqualTo("DEFAULT");
        String reallocated = allocate(http, admin, owner);
        assertThat(reallocated).isNotEqualTo(studio);
        assertThat(directory.find(reallocated).orElseThrow().info().design()).isEqualTo("default");
    }

    @Test
    void adminMayChangeOnlyPublicStudioAndRequiresAdminRole() {
        LoftHttp http = new LoftHttp(port);
        String admin = http.devLogin("owner@example.com", "사장님");
        String guest = http.devLogin("design-guest@example.com", "손님");
        String route = "/api/admin/studios/public-1/design";
        assertCode(http.send("PUT", route, guest, "{\"design\":\"live\"}", true), 403, "COM-403");
        assertCode(http.send("PUT", route, admin, "{\"design\":\"unknown\"}", true), 400, "STU-029");
        assertThat(http.send("PUT", route, admin, "{\"design\":\"live\"}", true).body())
                .isEqualTo("{\"design\":\"live\"}");
        assertThat(http.get("/api/studios/public-1", guest).body()).contains("\"design\":\"live\"");
    }

    static String allocate(LoftHttp http, String admin, String owner) throws Exception {
        ObjectMapper json = new ObjectMapper();
        var applied = http.send("POST", "/api/studio-applications", owner, "{\"name\":\"디자인방\",\"intro\":\"\"}", true);
        assertThat(applied.statusCode()).isEqualTo(201);
        String id = json.readTree(applied.body()).get("id").asText();
        var approved = http.send("POST", "/api/admin/studio-applications/" + id + "/approve", admin, null, true);
        assertThat(approved.statusCode()).isEqualTo(200);
        return json.readTree(approved.body()).get("studioId").asText();
    }

    private static HttpResponse<String> put(
            LoftHttp http, @org.jspecify.annotations.Nullable String cookie, String design) {
        return http.send("PUT", "/api/me/studio/design", cookie, "{\"design\":\"" + design + "\"}", true);
    }
}
