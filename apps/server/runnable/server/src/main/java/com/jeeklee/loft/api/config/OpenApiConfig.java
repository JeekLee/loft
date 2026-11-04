package com.jeeklee.loft.api.config;

import com.jeeklee.loft.api.error.ErrorResponse;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.media.ObjectSchema;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.servers.Server;
import java.util.List;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * The REST API's OpenAPI document (springdoc). Served only under the {@code dev} profile ({@code /v3/api-docs},
 * {@code /swagger-ui.html}); production disables it ({@code springdoc.*.enabled=false}). The committed copy
 * {@code apps/server/runnable/server/openapi/loft-api.json} is the input of the web's generated types.
 *
 * <p>Registers what every BC's description shares: the {@link ErrorResponse} schema (BC code refers to it as
 * {@code #/components/schemas/ErrorResponse}; it may not import this package) and the two security schemes (the
 * {@code LOFT_SESSION} cookie and the double-submit {@code X-XSRF-TOKEN} header).
 */
@Configuration(proxyBeanMethods = false)
public class OpenApiConfig {

    @Bean
    OpenAPI loftOpenApi() {
        Components components = new Components()
                .addSecuritySchemes(
                        "session",
                        new SecurityScheme()
                                .type(SecurityScheme.Type.APIKEY)
                                .in(SecurityScheme.In.COOKIE)
                                .name("LOFT_SESSION")
                                .description("Login session cookie (HttpOnly), set by the Google login"))
                .addSecuritySchemes(
                        "xsrf",
                        new SecurityScheme()
                                .type(SecurityScheme.Type.APIKEY)
                                .in(SecurityScheme.In.HEADER)
                                .name("X-XSRF-TOKEN")
                                .description("Required on every unsafe method: the value of the XSRF-TOKEN cookie"));
        components.addSchemas(
                "ErrorResponse",
                new ObjectSchema()
                        .description("Every error body (" + ErrorResponse.class.getSimpleName() + ")")
                        .addProperty(
                                "code",
                                new StringSchema()
                                        .description("e.g. COM-401, IDN-001")
                                        .example("IDN-001"))
                        .addProperty("message", new StringSchema().description("Human-readable, English"))
                        .addProperty("timestamp", new StringSchema().format("date-time"))
                        .required(List.of("code", "message", "timestamp")));
        return new OpenAPI()
                .info(new Info()
                        .title("Loft API")
                        .version("v1")
                        .description("REST API of Loft. Errors: {code, message, timestamp}; ids are strings."))
                // Fixed relative server: the document (and the committed copy) never depends on the host or port.
                .servers(List.of(new Server().url("/")))
                .components(components);
    }
}
