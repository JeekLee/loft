package com.jeeklee.loft.studio.api;

import static com.jeeklee.loft.studio.api.StudioApiIT.assertCode;

import com.jeeklee.loft.support.IntegrationTest;
import com.jeeklee.loft.support.LoftHttp;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

/**
 * With {@code loft.features.studios=false} (the production default, parallel rule 11 / ruling R18) every studio
 * endpoint answers as if it did not exist: 404 {@code COM-404}, for users and admins alike.
 */
@IntegrationTest
@ActiveProfiles("e2e")
@TestPropertySource(
        properties = {"loft.identity.admin-bootstrap.email=owner@example.com", "loft.features.studios=false"})
class StudioApiDisabledIT {

    @LocalServerPort
    int port;

    @Test
    void everyStudioEndpointIs404() {
        LoftHttp http = new LoftHttp(port);
        String admin = http.devLogin("owner@example.com", "사장님");
        String luna = http.devLogin("luna@example.com", "루나");
        String id = "0190a000-0000-7000-8000-000000000000";

        assertCode(http.get("/api/me/studio", luna), 404, "COM-404");
        assertCode(
                http.send("POST", "/api/studio-applications", luna, "{\"name\":\"방\",\"intro\":\"\"}", true),
                404,
                "COM-404");
        assertCode(http.send("POST", "/api/me/studio/notices/" + id + "/ack", luna, null, true), 404, "COM-404");
        assertCode(http.send("PUT", "/api/me/studio/name", luna, "{\"name\":\"방\"}", true), 404, "COM-404");
        assertCode(
                http.send("PUT", "/api/me/studio/lock", luna, "{\"password\":\"open-sesame\"}", true), 404, "COM-404");
        assertCode(http.send("DELETE", "/api/me/studio/lock", luna, null, true), 404, "COM-404");
        assertCode(http.send("POST", "/api/me/studio/return", luna, null, true), 404, "COM-404");
        assertCode(http.get("/api/admin/studio-applications", admin), 404, "COM-404");
        assertCode(
                http.send("POST", "/api/admin/studio-applications/" + id + "/approve", admin, null, true),
                404,
                "COM-404");
        assertCode(
                http.send(
                        "POST", "/api/admin/studio-applications/" + id + "/reject", admin, "{\"reason\":\"x\"}", true),
                404,
                "COM-404");
        assertCode(http.get("/api/admin/studios", admin), 404, "COM-404");
        assertCode(
                http.send("POST", "/api/admin/studios/public-1/revoke", admin, "{\"reason\":\"x\"}", true),
                404,
                "COM-404");
    }
}
