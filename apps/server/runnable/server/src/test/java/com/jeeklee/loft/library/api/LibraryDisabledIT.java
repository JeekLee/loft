package com.jeeklee.loft.library.api;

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
@TestPropertySource(properties = "loft.features.bag-library=false")
class LibraryDisabledIT {
    @LocalServerPort
    int port;

    @Test
    void everyLibraryMappingIsAbsentAndOldUploadsRemain() {
        LoftHttp http = new LoftHttp(port);
        String cookie = http.devLogin("library-disabled@example.com", "이전");
        String id = "0190a000-0000-7000-8000-000000000000";
        for (String route : List.of(
                "GET /api/library",
                "POST /api/library/folders",
                "PATCH /api/library/folders/" + id,
                "POST /api/library/folders/" + id + "/move",
                "DELETE /api/library/folders/" + id,
                "POST /api/library/soundcloud/resolve",
                "POST /api/library/items/soundcloud",
                "POST /api/library/items/upload",
                "PUT /api/library/items/" + id + "/folders",
                "DELETE /api/library/items/" + id + "/folders/" + id,
                "DELETE /api/library/items/" + id,
                "POST /api/library/items/" + id + "/enqueue")) {
            String[] parts = route.split(" ");
            var r = http.send(parts[0], parts[1], cookie, parts[0].equals("GET") ? null : "{}", true);
            assertThat(r.statusCode()).as(route + " " + r.body()).isEqualTo(404);
            assertThat(r.body()).contains("\"code\":\"COM-404\"");
        }
        assertThat(http.get("/api/me/uploads", cookie).statusCode()).isEqualTo(200);
    }
}
