package dev.jeeklee.loft.api.openapi;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import dev.jeeklee.loft.support.IntegrationTest;
import dev.jeeklee.loft.support.LoftHttp;
import java.io.IOException;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;

/**
 * The {@code dev} profile serves the API description and Swagger UI, and the served document is the committed
 * {@code apps/server/api/openapi/loft-api.json} that the web types are generated from ({@code pnpm --filter
 * @loft/web gen:api}). A drift fails here; {@code ./gradlew :api:openApiSpec} rewrites the file (it runs this
 * test with {@code loft.openapi.write=true}).
 */
@IntegrationTest
@ActiveProfiles("dev")
class OpenApiDevIT {

    private static final ObjectMapper JSON = new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT);

    @LocalServerPort
    int port;

    @Test
    void swaggerUiIsServed() {
        HttpResponse<String> response = new LoftHttp(port).get("/swagger-ui/index.html", null);

        assertThat(response.statusCode()).isEqualTo(200);
    }

    @Test
    void servedDocumentDescribesTheContractAndMatchesTheCommittedFile() throws IOException {
        HttpResponse<String> response = new LoftHttp(port).get("/v3/api-docs", null);
        assertThat(response.statusCode()).isEqualTo(200);
        JsonNode served = JSON.readTree(response.body());

        assertThat(served.at("/paths/~1api~1me/get")).isNotEmpty();
        assertThat(served.at("/paths/~1api~1me/delete")).isNotEmpty();
        assertThat(served.at("/paths/~1api~1me~1nickname/put")).isNotEmpty();
        assertThat(served.at("/paths/~1api~1logout/post")).isNotEmpty();
        assertThat(served.at("/paths/~1oauth2~1authorization~1google/get")).isNotEmpty();
        assertThat(served.at("/paths/~1api~1dev~1login").isMissingNode())
                .as("dev login is not part of the contract")
                .isTrue();
        assertThat(served.at("/components/schemas/Viewer")).isNotEmpty();
        assertThat(served.at("/components/schemas/ErrorResponse")).isNotEmpty();
        // Every documented error code of the contract appears.
        for (String code :
                new String[] {"COM-401", "COM-403", "COM-400", "COM-409", "IDN-001", "IDN-002", "IDN-003", "IDN-004"}) {
            assertThat(response.body()).as(code).contains(code);
        }

        // The committed copy (the server url is fixed to "/", so the random port never shows up).
        String expected = JSON.writeValueAsString(served) + "\n";
        Path file = Path.of(Objects.requireNonNull(
                System.getProperty("loft.openapiSpec"), "loft.openapiSpec is set by the Gradle test tasks"));
        if (Boolean.getBoolean("loft.openapi.write")) {
            Files.writeString(file, expected, StandardCharsets.UTF_8);
        }
        assertThat(Files.exists(file))
                .as("%s missing: run ./gradlew :api:openApiSpec", file)
                .isTrue();
        assertThat(Files.readString(file, StandardCharsets.UTF_8))
                .as("%s is stale: run ./gradlew :api:openApiSpec, then pnpm --filter @loft/web gen:api", file)
                .isEqualTo(expected);
    }
}
