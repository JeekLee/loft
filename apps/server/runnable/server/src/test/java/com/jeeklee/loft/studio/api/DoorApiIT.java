package com.jeeklee.loft.studio.api;

import static org.assertj.core.api.Assertions.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jeeklee.loft.identity.application.repository.UserRepository;
import com.jeeklee.loft.shared.ratelimit.RateLimited;
import com.jeeklee.loft.studio.api.api.DoorApi;
import com.jeeklee.loft.studio.application.service.StudioAllocationService;
import com.jeeklee.loft.studio.application.service.StudioApplicationService;
import com.jeeklee.loft.studio.domain.model.common.MemberId;
import com.jeeklee.loft.studio.domain.model.studio.DoorPhoto;
import com.jeeklee.loft.support.IntegrationTest;
import com.jeeklee.loft.support.LoftHttp;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.*;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

@IntegrationTest
@ActiveProfiles("e2e")
@TestPropertySource(properties = "loft.identity.admin-bootstrap.email=owner@example.com")
class DoorApiIT {
    @LocalServerPort
    int port;

    @Autowired
    UserRepository users;

    @Autowired
    org.springframework.jdbc.core.JdbcTemplate jdbc;

    @Autowired
    StudioApplicationService applications;

    @Autowired
    StudioAllocationService allocation;

    @Autowired
    com.jeeklee.loft.shared.setting.storage.ImageObjects images;

    @Autowired
    com.jeeklee.loft.track.application.service.TrackService uploads;

    @Autowired
    com.jeeklee.loft.studio.application.repository.StudioRepository studios;

    private final ObjectMapper json = new ObjectMapper();

    @Test
    void fixedLengthOversizeIsRejectedBeforeAnyBodyIsSent() throws Exception {
        assertBoundedUpload(false);
    }

    @Test
    void chunkedOversizeIsRejectedAfterOnlyMaxPlusOneBytesWithoutTerminatingTheBody() throws Exception {
        assertBoundedUpload(true);
    }

    private void assertBoundedUpload(boolean chunked) throws Exception {
        String session = new LoftHttp(port).devLogin("bounded@example.com", "사진주인");
        try (var socket = new java.net.Socket("localhost", port)) {
            socket.setSoTimeout(3000);
            var output = socket.getOutputStream();
            String headers = "PUT /api/me/studio/door-photo HTTP/1.1\r\nHost: localhost:" + port
                    + "\r\nContent-Type: image/png\r\nCookie: " + session + "; XSRF-TOKEN=" + LoftHttp.XSRF
                    + "\r\nX-XSRF-TOKEN: " + LoftHttp.XSRF + "\r\nConnection: close\r\n"
                    + (chunked ? "Transfer-Encoding: chunked\r\n" : "Content-Length: 1000000000\r\n") + "\r\n";
            output.write(headers.getBytes(java.nio.charset.StandardCharsets.US_ASCII));
            if (chunked) {
                output.write(Integer.toHexString(DoorPhoto.MAX_BYTES + 1)
                        .getBytes(java.nio.charset.StandardCharsets.US_ASCII));
                output.write("\r\n".getBytes(java.nio.charset.StandardCharsets.US_ASCII));
                output.write(new byte[DoorPhoto.MAX_BYTES + 1]);
                output.write("\r\n".getBytes(java.nio.charset.StandardCharsets.US_ASCII));
                // No final chunk: response must arrive without waiting for the rest of the stream.
            }
            output.flush();
            var input = new java.io.BufferedReader(
                    new java.io.InputStreamReader(socket.getInputStream(), java.nio.charset.StandardCharsets.UTF_8));
            assertThat(input.readLine()).contains("400");
            String line;
            boolean found = false;
            while ((line = input.readLine()) != null) {
                if (line.contains("STU-017")) {
                    found = true;
                    break;
                }
            }
            assertThat(found).isTrue();
        }
    }

    @Test
    void authenticatedVersionedPhotoLifecycleAndPermissions() throws Exception {
        var http = new LoftHttp(port);
        String admin = http.devLogin("owner@example.com", "사장님");
        String owner = http.devLogin("door@example.com", "사진주인");
        String guest = http.devLogin("guest@example.com", "손님");
        MemberId member = new MemberId(users.findByGoogleSubject("dev:door@example.com")
                .orElseThrow()
                .id()
                .value());
        String id = allocation
                .approve(applications.submit(member, "문", "private"), member)
                .studioId()
                .value();
        String path = "/api/studios/" + id + "/door-photo?v=";
        assertThat(http.get(path + 1, null).statusCode()).isEqualTo(401);
        assertThat(http.send("PUT", "/api/me/studio/door-plate", owner, "{\"color\":\"SKY\"}", false)
                        .statusCode())
                .isEqualTo(403);
        assertThat(http.send("PUT", "/api/me/studio/door-intro", guest, "{\"intro\":\"x\"}", true)
                        .statusCode())
                .isEqualTo(403);
        assertThat(http.send("PUT", "/api/me/studio/door-plate", owner, "{\"color\":\"SKY\"}", true)
                        .statusCode())
                .isEqualTo(200);
        var introResponse = http.send("PUT", "/api/me/studio/door-intro", owner, "{\"intro\":\"가\\r\\n🙂\"}", true);
        assertThat(json.readTree(introResponse.body()).path("doorIntro").asText())
                .isEqualTo("가 🙂");
        assertThat(upload(owner, new byte[20]).statusCode()).isEqualTo(400);
        var image = new BufferedImage(DoorPhoto.SIZE, DoorPhoto.SIZE, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < DoorPhoto.SIZE; y++) for (int x = 0; x < DoorPhoto.SIZE; x++) image.setRGB(x, y, 0x6e96e6);
        var out = new ByteArrayOutputStream();
        ImageIO.write(image, "png", out);
        var uploaded = upload(owner, out.toByteArray());
        assertThat(uploaded.statusCode()).isEqualTo(200);
        long version = json.readTree(uploaded.body()).path("version").asLong();
        var read = http.get(path + version, guest);
        assertThat(read.statusCode()).isEqualTo(200);
        assertThat(read.headers().firstValue("Cache-Control")).contains("private, max-age=31536000, immutable");
        assertThat(read.headers().firstValue("Content-Type")).contains("image/png");
        assertThat(http.get(path + (version + 1), guest).statusCode()).isEqualTo(404);
        assertThat(http.get("/api/studios/" + id, guest).body())
                .contains("\"doorPhotoVersion\":" + version, "\"plateColor\":\"SKY\"", "\"doorIntro\":\"가 ")
                .doesNotContain("private");
        assertThat(http.get("/api/admin/studios", admin).body()).contains("\"doorPhotoVersion\":" + version);
        assertThat(http.send("DELETE", "/api/admin/studios/" + id + "/door-photo", guest, null, true)
                        .statusCode())
                .isEqualTo(403);
        assertThat(http.send("DELETE", "/api/admin/studios/" + id + "/door-photo", admin, null, true)
                        .statusCode())
                .isEqualTo(204);
        assertThat(http.get(path + version, guest).statusCode()).isEqualTo(404);
        long next = json.readTree(upload(owner, out.toByteArray()).body())
                .path("version")
                .asLong();
        assertThat(next).isGreaterThan(version);
        assertThat(http.send("DELETE", "/api/me/studio/door-photo", owner, null, true)
                        .statusCode())
                .isEqualTo(204);
        assertThat(http.get(path + next, guest).statusCode()).isEqualTo(404);
        jdbc.update("update loft.users set role = 'USER' where google_subject = 'dev:owner@example.com'");
        assertThat(http.send("DELETE", "/api/admin/studios/" + id + "/door-photo", admin, null, true)
                        .statusCode())
                .isEqualTo(204);
        admin = http.refresh(admin);
        assertThat(http.send("DELETE", "/api/admin/studios/" + id + "/door-photo", admin, null, true)
                        .statusCode())
                .isEqualTo(403);
    }

    @Test
    void returnRevokeAndAccountDeletionRemoveStoredPhotos() throws Exception {
        var http = new LoftHttp(port);
        String admin = http.devLogin("owner@example.com", "사장님");
        for (String action : java.util.List.of("return", "revoke", "account")) {
            String email = action + "@example.com";
            String session = http.devLogin(email, "문주인");
            MemberId member = new MemberId(
                    users.findByGoogleSubject("dev:" + email).orElseThrow().id().value());
            var id = allocation
                    .approve(applications.submit(member, "문", ""), member)
                    .studioId();
            var image = new BufferedImage(DoorPhoto.SIZE, DoorPhoto.SIZE, BufferedImage.TYPE_INT_RGB);
            for (int y = 0; y < DoorPhoto.SIZE; y++)
                for (int x = 0; x < DoorPhoto.SIZE; x++) image.setRGB(x, y, 0x6e96e6);
            var bytes = new ByteArrayOutputStream();
            ImageIO.write(image, "png", bytes);
            assertThat(upload(session, bytes.toByteArray()).statusCode()).isEqualTo(200);
            String key = studios.findById(id).orElseThrow().doorPhoto().key();
            if (action.equals("return")) allocation.returnStudio(member);
            else if (action.equals("revoke")) allocation.revoke(id, member, "removed");
            else
                assertThat(http.send("DELETE", "/api/me", session, null, true).statusCode())
                        .isEqualTo(204);
            uploads.removeQueuedObjects();
            assertThatThrownBy(() -> images.read(key))
                    .isInstanceOf(com.jeeklee.loft.shared.setting.storage.ObjectStoreException.class);
        }
    }

    @Autowired
    org.springframework.transaction.PlatformTransactionManager transactions;

    @Test
    void storedLegacyPhotoIsServedByteForByteAndCannotBeUploadedAgain() throws Exception {
        var http = new LoftHttp(port);
        String session = http.devLogin("legacy@example.com", "사진주인");
        var owner = new MemberId(users.findByGoogleSubject("dev:legacy@example.com")
                .orElseThrow()
                .id()
                .value());
        var id =
                allocation.approve(applications.submit(owner, "옛사진", ""), owner).studioId();
        var image = new BufferedImage(20, 20, BufferedImage.TYPE_INT_RGB);
        image.setRGB(0, 0, 0x123456);
        var output = new ByteArrayOutputStream();
        ImageIO.write(image, "png", output);
        byte[] legacy = output.toByteArray();
        String key = "door-photos/" + id.value() + "/1.png";
        new org.springframework.transaction.support.TransactionTemplate(transactions).executeWithoutResult(status -> {
            images.put(key, legacy, "image/png");
            studios.save(studios.findById(id).orElseThrow().replaceDoorPhoto(key));
            images.confirm(key);
        });
        var request = HttpRequest.newBuilder(
                        URI.create("http://localhost:" + port + "/api/studios/" + id.value() + "/door-photo?v=1"))
                .header("Cookie", session)
                .GET()
                .build();
        var response = HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofByteArray());
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body()).isEqualTo(legacy);
        assertThat(upload(session, legacy).statusCode()).isEqualTo(400);
    }

    @Test
    void detailedFullColourPhotoAboveTheOldStorageLimitRoundTrips() throws Exception {
        var http = new LoftHttp(port);
        String session = http.devLogin("detailed@example.com", "사진주인");
        var owner = new MemberId(users.findByGoogleSubject("dev:detailed@example.com")
                .orElseThrow()
                .id()
                .value());
        var id =
                allocation.approve(applications.submit(owner, "새사진", ""), owner).studioId();
        var image = new BufferedImage(96, 96, BufferedImage.TYPE_INT_RGB);
        var random = new java.util.Random(613);
        for (int y = 0; y < 96; y++) for (int x = 0; x < 96; x++) image.setRGB(x, y, random.nextInt(0x1000000));
        var output = new ByteArrayOutputStream();
        ImageIO.write(image, "png", output);
        assertThat(output.size()).isGreaterThan(16384);
        var uploaded = upload(session, output.toByteArray());
        assertThat(uploaded.statusCode()).isEqualTo(200);
        long version = json.readTree(uploaded.body()).path("version").asLong();
        var request = HttpRequest.newBuilder(URI.create(
                        "http://localhost:" + port + "/api/studios/" + id.value() + "/door-photo?v=" + version))
                .header("Cookie", session)
                .GET()
                .build();
        var response = HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofByteArray());
        assertThat(response.statusCode()).isEqualTo(200);
        var decoded = ImageIO.read(new java.io.ByteArrayInputStream(response.body()));
        assertThat(decoded.getWidth()).isEqualTo(96);
        assertThat(decoded.getRGB(25, 42)).isEqualTo(image.getRGB(25, 42));
    }

    @Test
    void writesHavePerEndpointRateLimits() {
        for (var method : DoorApi.class.getMethods()) {
            if (method.getName().equals("getDoorPhoto")) continue;
            RateLimited limit = method.getAnnotation(RateLimited.class);
            assertThat(limit).as(method.getName()).isNotNull();
            assertThat(limit.permits()).isEqualTo(method.getName().equals("putDoorPhoto") ? 6 : 30);
        }
    }

    private HttpResponse<String> upload(String session, byte[] png) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/me/studio/door-photo"))
                .header("Cookie", session + "; XSRF-TOKEN=" + LoftHttp.XSRF)
                .header("X-XSRF-TOKEN", LoftHttp.XSRF)
                .header("Content-Type", "image/png")
                .PUT(HttpRequest.BodyPublishers.ofByteArray(png))
                .build();
        return HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString());
    }
}
