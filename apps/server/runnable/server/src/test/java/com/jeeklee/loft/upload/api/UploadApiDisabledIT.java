package com.jeeklee.loft.upload.api;

import static com.jeeklee.loft.upload.api.UploadApiIT.assertCode;
import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.support.IntegrationTest;
import com.jeeklee.loft.support.LoftHttp;
import com.jeeklee.loft.upload.application.testing.Mp3Fixtures;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

/**
 * With {@code loft.features.playback=false} (the production default, rule 11 / ruling R16) every upload endpoint,
 * the local storage read path included, answers as if it did not exist.
 */
@IntegrationTest
@ActiveProfiles("e2e")
@TestPropertySource(properties = "loft.features.playback=false")
class UploadApiDisabledIT {

    @LocalServerPort
    int port;

    @Test
    void everyUploadEndpointIs404() {
        LoftHttp http = new LoftHttp(port);
        String luna = http.devLogin("luna@example.com", "루나");
        String id = "0190a000-0000-7000-8000-000000000000";

        assertCode(
                new Multipart()
                        .file("file", "a.mp3", "audio/mpeg", Mp3Fixtures.cbr(10))
                        .send(port, "POST", "/api/uploads", luna, true),
                404,
                "COM-404");
        assertCode(http.get("/api/me/uploads", luna), 404, "COM-404");
        assertCode(http.send("PATCH", "/api/uploads/" + id, luna, "{\"title\":\"x\"}", true), 404, "COM-404");
        assertCode(
                new Multipart()
                        .file("cover", "c.png", "image/png", Mp3Fixtures.png(10))
                        .send(port, "PUT", "/api/uploads/" + id + "/cover", luna, true),
                404,
                "COM-404");
        assertCode(http.send("DELETE", "/api/uploads/" + id, luna, null, true), 404, "COM-404");
        assertCode(http.get("/api/uploads/" + id + "/lyrics", luna), 404, "COM-404");
        assertThat(Multipart.getBytes(
                                port, "/api/storage/local/covers/" + id + "-0123456789abcdef.png?exp=9999999999&sig=x")
                        .statusCode())
                .isEqualTo(404);
    }
}
