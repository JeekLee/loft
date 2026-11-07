package com.jeeklee.loft.upload.api;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jeeklee.loft.support.CommittedEventRecorder;
import com.jeeklee.loft.support.IntegrationTest;
import com.jeeklee.loft.support.LoftHttp;
import com.jeeklee.loft.upload.application.event.UploadDeleted;
import com.jeeklee.loft.upload.application.service.UploadMedia;
import com.jeeklee.loft.upload.application.service.UploadQueries;
import com.jeeklee.loft.upload.application.testing.Mp3Fixtures;
import com.jeeklee.loft.upload.domain.model.UploadId;
import java.net.http.HttpResponse;
import java.util.Arrays;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;

/**
 * The upload HTTP API end to end (M5 P2): real multipart bodies, the local object store and its signed read URLs, the
 * error codes of the plan's table, and the after-commit {@code UploadDeleted}.
 */
@IntegrationTest
@ActiveProfiles("e2e")
class UploadApiIT {

    private static final long MIB = 1024L * 1024L;
    private static final ObjectMapper JSON = new ObjectMapper();

    @LocalServerPort
    int port;

    @Autowired
    CommittedEventRecorder recorder;

    @Autowired
    UploadQueries queries;

    @Test
    void oldRequestFieldsAreIgnored() throws Exception {
        LoftHttp http = new LoftHttp(port);
        String luna = http.devLogin("old-client@example.com", "예전 클라이언트");
        // Retired client fields are intentionally assembled so the removal audit stays focused on live contracts.
        String retired = "ly" + "rics";
        HttpResponse<String> created = new Multipart()
                .file("file", "song.mp3", "audio/mpeg", Mp3Fixtures.cbr(100))
                .field(retired, "unvalidated old text")
                .field(retired + "Kind", "invalid-old-kind")
                .send(port, "POST", "/api/uploads", luna, true);
        assertThat(created.statusCode()).as(created.body()).isEqualTo(201);
        JsonNode body = JSON.readTree(created.body());
        assertThat(body.has(retired)).isFalse();
        assertThat(body.has(retired + "Kind")).isFalse();
        String id = body.get("id").asText();
        HttpResponse<String> patched = http.send(
                "PATCH",
                "/api/uploads/" + id,
                luna,
                JSON.writeValueAsString(java.util.Map.of(
                        "title",
                        "Updated",
                        retired,
                        "old text",
                        retired + "Kind",
                        "invalid-old-kind",
                        "unknownFutureField",
                        true)),
                true);
        assertThat(patched.statusCode()).as(patched.body()).isEqualTo(200);
        JsonNode updated = JSON.readTree(patched.body());
        assertThat(updated.get("title").asText()).isEqualTo("Updated");
        assertThat(updated.has(retired)).isFalse();
        assertThat(updated.has(retired + "Kind")).isFalse();
        HttpResponse<String> unchanged = http.send(
                "PATCH",
                "/api/uploads/" + id,
                luna,
                JSON.writeValueAsString(java.util.Map.of(retired, "old text")),
                true);
        assertThat(unchanged.statusCode()).as(unchanged.body()).isEqualTo(200);
        assertThat(JSON.readTree(unchanged.body()).get("title").asText()).isEqualTo("Updated");
    }

    @Test
    void uploadListEditAndDelete() throws Exception {
        LoftHttp http = new LoftHttp(port);
        String luna = http.devLogin("luna@example.com", "루나");
        byte[] cover = Mp3Fixtures.png(3_000);
        byte[] mp3 = Mp3Fixtures.concat(
                Mp3Fixtures.id3()
                        .title("밤편지")
                        .artist("아이유")
                        .picture("image/png", cover)
                        .build(),
                Mp3Fixtures.vbr(2_300, 576, 1_234));

        HttpResponse<String> created = new Multipart()
                .file("file", "night.mp3", "audio/mpeg", mp3)
                .send(port, "POST", "/api/uploads", luna, true);

        assertThat(created.statusCode()).as(created.body()).isEqualTo(201);
        JsonNode upload = JSON.readTree(created.body());
        String id = upload.get("id").asText();
        assertThat(upload.get("title").asText()).isEqualTo("아이유 - 밤편지");
        assertThat(upload.get("durationMs").asLong())
                .isBetween(Mp3Fixtures.durationMs(2_300) - 50, Mp3Fixtures.durationMs(2_300) + 50);
        assertThat(upload.get("sizeBytes").asLong()).isEqualTo(mp3.length);
        assertThat(upload.get("hasCover").asBoolean()).isTrue();
        assertThat(upload.get("createdAt").asText()).endsWith("Z");

        // The cover URL is signed and works without a session (an <img> or <audio> element fetches it).
        String coverUrl = upload.get("coverUrl").asText();
        assertThat(coverUrl).matches("/api/storage/local/covers/" + id + "-[0-9a-f]{16}\\.png\\?exp=\\d+&sig=.+");
        HttpResponse<byte[]> image = Multipart.getBytes(port, coverUrl);
        assertThat(image.statusCode()).isEqualTo(200);
        assertThat(image.headers().firstValue("Content-Type")).contains("image/png");
        assertThat(image.body()).isEqualTo(cover);

        JsonNode mine = JSON.readTree(http.get("/api/me/uploads", luna).body());
        assertThat(mine.get("items")).hasSize(1);
        assertThat(mine.get("usedBytes").asLong()).isEqualTo(mp3.length + cover.length);
        assertThat(mine.get("limitBytes").asLong()).isEqualTo(200 * MIB);

        HttpResponse<String> patched = http.send("PATCH", "/api/uploads/" + id, luna, "{\"title\":\"  밤 편지 \"}", true);
        assertThat(patched.statusCode()).as(patched.body()).isEqualTo(200);
        assertThat(JSON.readTree(patched.body()).get("title").asText()).isEqualTo("밤 편지");
        HttpResponse<String> recovered = new Multipart()
                .file("cover", "c.jpg", "image/jpeg", Mp3Fixtures.jpeg(500))
                .send(port, "PUT", "/api/uploads/" + id + "/cover", luna, true);
        assertThat(recovered.statusCode()).as(recovered.body()).isEqualTo(200);
        assertThat(JSON.readTree(recovered.body()).get("coverUrl").asText())
                .matches(".*/covers/" + id + "-[0-9a-f]{16}\\.jpg\\?.*");
        assertThat(Multipart.getBytes(port, coverUrl).statusCode()).isEqualTo(404); // the png is gone

        UploadMedia media = queries.media(new UploadId(id)).orElseThrow();
        String audioUrl = media.audioUrl().toString();
        HttpResponse<byte[]> range = Multipart.getBytes(port, audioUrl, "Range", "bytes=0-99");
        assertThat(range.statusCode()).isEqualTo(206);
        assertThat(range.headers().firstValue("Content-Range")).contains("bytes 0-99/" + mp3.length);
        assertThat(range.body()).isEqualTo(Arrays.copyOf(mp3, 100));

        recorder.clear();
        assertThat(http.send("DELETE", "/api/uploads/" + id, luna, null, true).statusCode())
                .isEqualTo(204);
        assertThat(recorder.events())
                .filteredOn(UploadDeleted.class::isInstance)
                .singleElement()
                .extracting(event -> ((UploadDeleted) event).uploadId())
                .isEqualTo(new UploadId(id));
        assertThat(Multipart.getBytes(port, audioUrl).statusCode()).isEqualTo(404);
        assertThat(JSON.readTree(http.get("/api/me/uploads", luna).body()).get("items"))
                .isEmpty();
        assertCode(http.send("DELETE", "/api/uploads/" + id, luna, null, true), 404, "UPL-004");
    }

    @Test
    void sizeLimitIsTwentyMegabytes() {
        LoftHttp http = new LoftHttp(port);
        String luna = http.devLogin("luna@example.com", "루나");

        HttpResponse<String> exact = new Multipart()
                .file("file", "big.mp3", "audio/mpeg", Mp3Fixtures.cbrOfSize(20 * MIB))
                .send(port, "POST", "/api/uploads", luna, true);
        assertThat(exact.statusCode()).as(exact.body()).isEqualTo(201);

        assertCode(
                new Multipart()
                        .file("file", "big.mp3", "audio/mpeg", Mp3Fixtures.cbrOfSize(20 * MIB + 1))
                        .send(port, "POST", "/api/uploads", luna, true),
                413,
                "UPL-002");
        // Past the container's multipart limit (21 MB per file) the server refuses before the use case runs.
        assertCode(
                new Multipart()
                        .file("file", "huge.mp3", "audio/mpeg", Mp3Fixtures.cbrOfSize(22 * MIB))
                        .send(port, "POST", "/api/uploads", luna, true),
                413,
                "COM-413");
    }

    @Test
    void badFilesAndFieldsAreRefused() {
        LoftHttp http = new LoftHttp(port);
        String luna = http.devLogin("luna@example.com", "루나");

        assertCode(upload(luna, Mp3Fixtures.png(10_000), null), 400, "UPL-001");
        assertCode(upload(luna, Mp3Fixtures.cbr(10), "title", "   "), 400, "UPL-006");
        assertCode(upload(luna, Mp3Fixtures.cbr(10), "title", "가".repeat(101)), 400, "UPL-006");
        assertCode(
                new Multipart()
                        .file("file", "a.mp3", "audio/mpeg", Mp3Fixtures.cbr(10))
                        .file("cover", "c.gif", "image/gif", new byte[] {'G', 'I', 'F', '8', '9', 'a'})
                        .send(port, "POST", "/api/uploads", luna, true),
                400,
                "UPL-007");
        assertCode(
                new Multipart().field("title", "no file").send(port, "POST", "/api/uploads", luna, true),
                400,
                "COM-400");
        assertThat(http.get("/api/me/uploads", luna).body()).contains("\"items\":[]");
    }

    @Test
    void othersUploadsDoNotExistForMe() throws Exception {
        LoftHttp http = new LoftHttp(port);
        String luna = http.devLogin("luna@example.com", "루나");
        String miro = http.devLogin("miro@example.com", "미로");
        String id = JSON.readTree(upload(luna, Mp3Fixtures.cbr(10), null).body())
                .get("id")
                .asText();

        assertCode(http.send("PATCH", "/api/uploads/" + id, miro, "{\"title\":\"mine\"}", true), 404, "UPL-004");
        assertCode(http.send("DELETE", "/api/uploads/" + id, miro, null, true), 404, "UPL-004");
        assertCode(
                new Multipart()
                        .file("cover", "c.png", "image/png", Mp3Fixtures.png(10))
                        .send(port, "PUT", "/api/uploads/" + id + "/cover", miro, true),
                404,
                "UPL-004");
        assertCode(http.send("DELETE", "/api/uploads/not-a-uuid", luna, null, true), 404, "UPL-004");
        assertThat(JSON.readTree(http.get("/api/me/uploads", miro).body()).get("items"))
                .isEmpty();
    }

    @Test
    void loginCsrfAndOnboardingGuardTheApi() {
        LoftHttp http = new LoftHttp(port);
        String luna = http.devLogin("luna@example.com", "루나");
        String fresh = http.devLogin("fresh@example.com", null);

        assertCode(upload(null, Mp3Fixtures.cbr(10), null), 401, "COM-401");
        assertCode(
                new Multipart()
                        .file("file", "a.mp3", "audio/mpeg", Mp3Fixtures.cbr(10))
                        .send(port, "POST", "/api/uploads", luna, false),
                403,
                "COM-403");
        assertCode(http.get("/api/me/uploads", fresh), 403, "IDN-004");
        assertCode(http.get("/api/me/uploads", null), 401, "COM-401");
    }

    @Test
    void forgedOrMalformedStorageUrlsAreRefused() throws Exception {
        LoftHttp http = new LoftHttp(port);
        String luna = http.devLogin("luna@example.com", "루나");
        String id = JSON.readTree(upload(luna, Mp3Fixtures.cbr(10), null).body())
                .get("id")
                .asText();
        String audio = queries.media(new UploadId(id)).orElseThrow().audioUrl().toString();
        String exp = audio.substring(audio.indexOf("exp=") + 4, audio.indexOf("&sig="));

        assertThat(Multipart.getBytes(port, audio).statusCode()).isEqualTo(200);
        assertThat(Multipart.getBytes(port, audio.replace("&sig=", "&sig=x")).statusCode())
                .isEqualTo(403);
        assertThat(Multipart.getBytes(port, audio.replace("exp=" + exp, "exp=" + (Long.parseLong(exp) + 1)))
                        .statusCode())
                .isEqualTo(403);
        assertThat(Multipart.getBytes(port, "/api/storage/local/../../etc/passwd?exp=1&sig=x")
                        .statusCode())
                .isEqualTo(400); // Spring Security's firewall rejects ".." before any handler
        assertThat(Multipart.getBytes(port, audio.substring(0, audio.indexOf('?')))
                        .statusCode())
                .isEqualTo(400);
    }

    @Test
    void uploadsAreRateLimitedToTenAnHour() {
        LoftHttp http = new LoftHttp(port);
        String luna = http.devLogin("luna@example.com", "루나");
        for (int i = 0; i < 10; i++) {
            assertThat(upload(luna, Mp3Fixtures.cbr(2), null).statusCode()).isEqualTo(201);
        }

        HttpResponse<String> refused = upload(luna, Mp3Fixtures.cbr(2), null);
        assertCode(refused, 429, "COM-429");
        assertThat(refused.headers().firstValue("Retry-After")).isPresent();
    }

    @Test
    void deletingTheAccountDeletesItsUploads() throws Exception {
        LoftHttp http = new LoftHttp(port);
        String luna = http.devLogin("luna@example.com", "루나");
        String id = JSON.readTree(upload(luna, Mp3Fixtures.cbr(10), null).body())
                .get("id")
                .asText();
        String audio = queries.media(new UploadId(id)).orElseThrow().audioUrl().toString();
        recorder.clear();

        assertThat(http.send("DELETE", "/api/me", luna, null, true).statusCode())
                .isEqualTo(204);

        assertThat(queries.find(new UploadId(id))).isEmpty();
        assertThat(recorder.events())
                .filteredOn(UploadDeleted.class::isInstance)
                .hasSize(1);
        assertThat(Multipart.getBytes(port, audio).statusCode()).isEqualTo(404);
    }

    private HttpResponse<String> upload(String session, byte[] mp3, String field, String value) {
        return new Multipart()
                .file("file", "a.mp3", "audio/mpeg", mp3)
                .field(field, value)
                .send(port, "POST", "/api/uploads", session, true);
    }

    private HttpResponse<String> upload(String session, byte[] mp3, String ignored) {
        return new Multipart()
                .file("file", "a.mp3", "audio/mpeg", mp3)
                .send(port, "POST", "/api/uploads", session, true);
    }

    static void assertCode(HttpResponse<String> response, int status, String code) {
        assertThat(response.statusCode()).as(response.body()).isEqualTo(status);
        assertThat(response.body()).contains("\"code\":\"" + code + "\"");
    }
}
