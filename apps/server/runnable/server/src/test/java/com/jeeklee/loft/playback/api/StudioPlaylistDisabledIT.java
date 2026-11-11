package com.jeeklee.loft.playback.api;

import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.support.IntegrationTest;
import com.jeeklee.loft.support.LoftHttp;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

@IntegrationTest
@ActiveProfiles("e2e")
@TestPropertySource(
        properties = {
            "loft.features.studio-playlist=false",
            "loft.identity.admin-bootstrap.email=playlist-disabled@example.com"
        })
class StudioPlaylistDisabledIT {
    @LocalServerPort
    int port;

    @Test
    void everyPlaylistMappingIs404WhenDisabled() {
        LoftHttp http = new LoftHttp(port);
        String cookie = http.devLogin("playlist-disabled@example.com", "사장님");
        for (String route : List.of(
                "GET /api/admin/studio-playlists",
                "POST /api/library/items/enqueue-batch",
                "GET /api/studios/public-1/playlist",
                "POST /api/studios/public-1/playlist",
                "DELETE /api/studios/public-1/playlist/0190a000-0000-7000-8000-000000000000",
                "PUT /api/studios/public-1/playlist/0190a000-0000-7000-8000-000000000000/position",
                "GET /api/studios/public-1/playlist/soundcloud/resolve?url=https://soundcloud.com/artist/song")) {
            String[] parts = route.split(" ");
            var response = http.send(parts[0], parts[1], cookie, parts[0].equals("GET") ? null : "{}", true);
            assertThat(response.statusCode()).as(route + " " + response.body()).isEqualTo(404);
            assertThat(response.body()).contains("COM-404");
        }
        assertThat(http.get("/api/studios/public-1/playback", cookie).statusCode())
                .isEqualTo(200);
    }
}
