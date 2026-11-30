package com.jeeklee.loft.api.config;

import com.jeeklee.loft.api.error.ErrorResponse;
import com.jeeklee.loft.shared.ratelimit.RateLimited;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.headers.Header;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.IntegerSchema;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.ObjectSchema;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.servers.Server;
import java.util.List;
import org.springdoc.core.customizers.OperationCustomizer;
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

    /**
     * Every {@link RateLimited} operation documents its {@code 429 COM-429} answer and the {@code Retry-After} header
     * (ruling R11), so the limit cannot be added without showing up in the API description.
     */
    @Bean
    OperationCustomizer rateLimitedResponses() {
        return (operation, handlerMethod) -> {
            RateLimited limit = handlerMethod.getMethodAnnotation(RateLimited.class);
            if (limit != null) {
                operation
                        .getResponses()
                        .addApiResponse(
                                "429",
                                new ApiResponse()
                                        .description("COM-429: more than " + limit.permits() + " calls in "
                                                + limit.windowSeconds() + " s (budget '" + limit.key()
                                                + "', per user); wait Retry-After seconds")
                                        .addHeaderObject(
                                                "Retry-After",
                                                new Header()
                                                        .description("Seconds until a call is allowed again")
                                                        .required(true)
                                                        .schema(new IntegerSchema()))
                                        .content(new Content()
                                                .addMediaType(
                                                        "application/json",
                                                        new MediaType()
                                                                .schema(new Schema<>()
                                                                        .$ref("#/components/schemas/ErrorResponse")))));
            }
            return operation;
        };
    }

    @Bean
    OpenAPI loftOpenApi() {
        Components components = new Components()
                .addSecuritySchemes(
                        "access",
                        new SecurityScheme()
                                .type(SecurityScheme.Type.APIKEY)
                                .in(SecurityScheme.In.COOKIE)
                                .name("__Host-LOFT_ACCESS")
                                .description("Verified ACCESS JWT cookie; HTTP dev/e2e uses LOFT_ACCESS"))
                .addSecuritySchemes(
                        "temp",
                        new SecurityScheme()
                                .type(SecurityScheme.Type.APIKEY)
                                .in(SecurityScheme.In.COOKIE)
                                .name("__Host-LOFT_TEMP")
                                .description(
                                        "Onboarding TEMP JWT; only GET /api/me and PUT nickname/avatar, never DELETE /api/me. HTTP dev/e2e: LOFT_TEMP"))
                .addSecuritySchemes(
                        "refresh",
                        new SecurityScheme()
                                .type(SecurityScheme.Type.APIKEY)
                                .in(SecurityScheme.In.COOKIE)
                                .name("__Host-LOFT_REFRESH")
                                .description("Opaque current-family bearer; HTTP dev/e2e: LOFT_REFRESH"))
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
