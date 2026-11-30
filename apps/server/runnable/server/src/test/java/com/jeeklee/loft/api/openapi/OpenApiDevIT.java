package com.jeeklee.loft.api.openapi;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.jeeklee.loft.api.error.ErrorResponse;
import com.jeeklee.loft.support.IntegrationTest;
import com.jeeklee.loft.support.LoftHttp;
import java.io.IOException;
import java.lang.reflect.RecordComponent;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;

/**
 * The {@code dev} profile serves the API description and Swagger UI, and the served document is the committed
 * {@code apps/server/runnable/server/openapi/loft-api.json} that the web types are generated from ({@code pnpm --filter
 * @loft/web gen:api}). A drift fails here; {@code ./gradlew :runnable:server:openApiSpec} rewrites the file (it runs this
 * test with {@code loft.openapi.write=true}).
 */
@IntegrationTest
@ActiveProfiles("dev")
class OpenApiDevIT {

    @org.springframework.beans.factory.annotation.Autowired
    org.springframework.context.ApplicationContext applicationContext;

    @Test
    void applicationExecutorRemainsVirtualWithTheWorldHostInstalled() throws Exception {
        var executor = applicationContext.getBean(
                "applicationTaskExecutor", org.springframework.core.task.AsyncTaskExecutor.class);
        assertThat(executor.submit(() -> Thread.currentThread().isVirtual())
                        .get(5, java.util.concurrent.TimeUnit.SECONDS))
                .isTrue();
    }

    private static final ObjectMapper JSON = new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT);

    @LocalServerPort
    int port;

    @Test
    void notificationContractDocumentsRequiredNullableFieldsAndPagingBounds() throws IOException {
        var served = JSON.readTree(new LoftHttp(port).get("/v3/api-docs", null).body());
        var schemas = served.at("/components/schemas");
        assertThat(schemas.at("/NotificationItem/required").toString())
                .contains("actor", "studio", "friendRequest", "id", "kind", "createdAt", "read");
        for (String field : List.of("actor", "studio", "friendRequest")) {
            assertThat(schemas.at("/NotificationItem/properties/" + field + "/oneOf")
                            .size())
                    .isEqualTo(2);
        }
        assertThat(schemas.at("/NotificationActor/properties/displayName/type").toString())
                .contains("null", "string");
        assertThat(schemas.at("/NotificationPage/required").toString()).contains("items", "unreadCount", "nextBefore");
        assertThat(served.at("/paths/~1api~1me~1notifications/get/parameters/1/schema/maximum")
                        .asInt())
                .isEqualTo(50);
    }

    @Test
    void announcementContractDocumentsRequiredFieldsAndCreationStatus() throws IOException {
        JsonNode served =
                JSON.readTree(new LoftHttp(port).get("/v3/api-docs", null).body());
        var schemas = served.at("/components/schemas");
        assertThat(schemas.at("/AdminStudio/required").toString()).contains("announcementCount");
        assertThat(schemas.at("/AnnouncementVisitor/required").toString())
                .contains("revision", "items", "nextChangeAt");
        assertThat(schemas.at("/AnnouncementItem/required").toString())
                .contains("id", "title", "body", "startDate", "endDate", "pinned", "version", "state", "endedAt");
        assertThat(schemas.at("/AnnouncementItem/properties/startDate/format").asText())
                .isEqualTo("date");
        assertThat(served.at(
                                "/paths/~1api~1me~1studio~1announcements/post/responses/201/content/application~1json/schema/$ref")
                        .asText())
                .isEqualTo("#/components/schemas/AnnouncementItem");
        assertThat(served.at(
                                "/paths/~1api~1admin~1studio-announcements/get/responses/200/content/application~1json/schema/items/$ref")
                        .asText())
                .isEqualTo("#/components/schemas/AnnouncementSummary");
    }

    @Test
    void studioDesignOperationsDocumentSuccessAndCooldownErrorSeparately() throws IOException {
        JsonNode served =
                JSON.readTree(new LoftHttp(port).get("/v3/api-docs", null).body());
        for (String path : new String[] {"~1api~1me~1studio~1design", "~1api~1admin~1studios~1{id}~1design"}) {
            JsonNode responses = served.at("/paths/" + path + "/put/responses");
            assertThat(responses
                            .at("/200/content/application~1json/schema/$ref")
                            .asText())
                    .isEqualTo("#/components/schemas/DesignResponse");
            assertThat(responses
                            .at("/429/content/application~1json/schema/$ref")
                            .asText())
                    .isEqualTo("#/components/schemas/ErrorResponse");
        }
    }

    /** The hand-written ErrorResponse schema is the real error body: same fields as the record and as a real 401. */
    @Test
    void errorResponseSchemaMatchesTheRealBody() throws IOException {
        LoftHttp http = new LoftHttp(port);
        JsonNode schema = JSON.readTree(http.get("/v3/api-docs", null).body()).at("/components/schemas/ErrorResponse");
        JsonNode realBody = JSON.readTree(http.get("/api/me", null).body());

        Set<String> documented = new TreeSet<>();
        schema.get("properties").fieldNames().forEachRemaining(documented::add);
        Set<String> required = new TreeSet<>();
        schema.get("required").forEach(name -> required.add(name.asText()));
        Set<String> record = new TreeSet<>();
        for (RecordComponent component : ErrorResponse.class.getRecordComponents()) {
            record.add(component.getName());
        }
        Set<String> real = new TreeSet<>();
        realBody.fieldNames().forEachRemaining(real::add);

        assertThat(documented).isEqualTo(record).isEqualTo(required).isEqualTo(real);
        realBody.fields()
                .forEachRemaining(field -> assertThat(field.getValue().isTextual())
                        .as(field.getKey())
                        .isTrue());
        assertThat(Instant.parse(realBody.get("timestamp").asText())).isNotNull();
    }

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
        for (String code : new String[] {
            "COM-401", "COM-403", "COM-400", "COM-409", "IDN-001", "IDN-002", "IDN-003", "SEC-001", "IDN-901", "IDN-905"
        }) {
            assertThat(response.body()).as(code).contains(code);
        }

        assertThat(served.at("/components/securitySchemes/session").isMissingNode())
                .isTrue();
        assertThat(served.at("/components/securitySchemes/access/name").asText())
                .isEqualTo("__Host-LOFT_ACCESS");
        assertThat(served.at("/components/securitySchemes/temp/name").asText()).isEqualTo("__Host-LOFT_TEMP");
        assertThat(served.at("/components/securitySchemes/refresh/name").asText())
                .isEqualTo("__Host-LOFT_REFRESH");
        for (String operation : List.of("/paths/~1api~1me~1nickname/put", "/paths/~1api~1me~1avatar/put")) {
            var security = served.at(operation + "/security");
            assertThat(security.size()).isEqualTo(2);
            assertThat(security.get(0).has("access") && security.get(0).has("xsrf"))
                    .isTrue();
            assertThat(security.get(1).has("temp") && security.get(1).has("xsrf"))
                    .isTrue();
        }
        assertThat(served.at("/paths/~1api~1me/delete/security/0").has("access"))
                .isTrue();
        assertThat(served.at("/paths/~1api~1me/delete/security/0").has("xsrf")).isTrue();
        for (String operation : List.of("/paths/~1api~1logout/post", "/paths/~1api~1auth~1refresh/post")) {
            var security = served.at(operation + "/security/0");
            assertThat(security.has("refresh") && security.has("xsrf")).isTrue();
        }
        assertThat(served.at("/paths/~1api~1auth~1csrf/get/operationId").asText())
                .isEqualTo("getCsrf");
        assertThat(served.at("/paths/~1api~1auth~1refresh/post/operationId").asText())
                .isEqualTo("refreshAuth");
        for (String code : List.of("401", "403", "409", "429", "503")) {
            var failure = served.at("/paths/~1api~1auth~1refresh/post/responses/" + code);
            assertThat(failure.at("/content/application~1json/schema/$ref").asText())
                    .isEqualTo("#/components/schemas/ErrorResponse");
            assertThat(failure.at("/headers/Set-Cookie").isMissingNode()).isTrue();
            assertThat(failure.at("/headers/X-Loft-Auth-Failure").isMissingNode())
                    .isTrue();
        }
        assertThat(served.at("/paths/~1api~1me/get/responses/200/headers/X-Loft-Token-Kind")
                        .isMissingNode())
                .isFalse();
        // Successful bodies are application/json (what the server sends), not */*.
        assertThat(served.at("/paths/~1api~1me/get/responses/200/content").fieldNames())
                .toIterable()
                .containsExactly("application/json");
        assertThat(served.at("/paths/~1api~1me~1nickname/put/responses/200/content")
                        .fieldNames())
                .toIterable()
                .containsExactly("application/json");

        // The committed copy (the server url is fixed to "/", so the random port never shows up).
        String expected = JSON.writeValueAsString(served) + "\n";
        Path file = Path.of(Objects.requireNonNull(
                System.getProperty("loft.openapiSpec"), "loft.openapiSpec is set by the Gradle test tasks"));
        if (Boolean.getBoolean("loft.openapi.write")) {
            Files.writeString(file, expected, StandardCharsets.UTF_8);
        }
        assertThat(Files.exists(file))
                .as("%s missing: run ./gradlew :runnable:server:openApiSpec", file)
                .isTrue();
        assertThat(Files.readString(file, StandardCharsets.UTF_8))
                .as(
                        "%s is stale: run ./gradlew :runnable:server:openApiSpec, then pnpm --filter @loft/web gen:api",
                        file)
                .isEqualTo(expected);
    }
}
