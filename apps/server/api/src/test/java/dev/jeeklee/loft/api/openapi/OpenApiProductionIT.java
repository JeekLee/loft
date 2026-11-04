package dev.jeeklee.loft.api.openapi;

import static org.assertj.core.api.Assertions.assertThat;

import dev.jeeklee.loft.support.IntegrationTest;
import dev.jeeklee.loft.support.LoftHttp;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.web.server.LocalServerPort;

/** Production (no profile) publishes no API description: the docs and the UI do not exist. */
@IntegrationTest
class OpenApiProductionIT {

    @LocalServerPort
    int port;

    @Test
    void apiDocsAndSwaggerUiAre404() {
        LoftHttp http = new LoftHttp(port);
        for (String path : new String[] {
            "/v3/api-docs",
            "/v3/api-docs.yaml",
            "/v3/api-docs/swagger-config",
            "/swagger-ui.html",
            "/swagger-ui/index.html"
        }) {
            HttpResponse<String> response = http.get(path, null);
            assertThat(response.statusCode()).as(path).isEqualTo(404);
            assertThat(response.body()).as(path).contains("\"code\":\"COM-404\"");
        }
    }
}
