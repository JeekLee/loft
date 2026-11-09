package com.jeeklee.loft.social.api;

import static org.assertj.core.api.Assertions.*;

import com.jeeklee.loft.support.*;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.*;

@IntegrationTest
@ActiveProfiles("e2e")
@TestPropertySource(properties = "loft.features.friends=false")
class FriendsDisabledIT {
    @LocalServerPort
    int port;

    @Test
    void everyMappingIsAbsent() {
        var http = new LoftHttp(port);
        String cookie = http.devLogin("social-off@example.com", "꺼짐");
        String id = "0190a000-0000-7000-8000-000000000000";
        for (String route : List.of(
                "GET /api/friends",
                "POST /api/friends/requests",
                "POST /api/friends/requests/" + id + "/accept",
                "POST /api/friends/requests/" + id + "/decline",
                "DELETE /api/friends/requests/" + id,
                "DELETE /api/friends/" + id,
                "GET /api/me/friend-settings",
                "PUT /api/me/friend-settings")) {
            String[] parts = route.split(" ");
            var r = http.send(parts[0], parts[1], cookie, parts[0].equals("GET") ? null : "{}", true);
            assertThat(r.statusCode()).as(route + " " + r.body()).isEqualTo(404);
        }
    }
}
