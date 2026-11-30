package com.jeeklee.loft.identity.api.config;

import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.responses.ApiResponses;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import java.util.List;
import java.util.Set;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Documents the identity endpoints that the security filter chain answers (no controller, so springdoc cannot see
 * them): {@code POST /api/logout} (U3, R2) and {@code GET /oauth2/authorization/google}. Also states that
 * {@code Viewer.nickname} and {@code Viewer.avatar} may be null, which springdoc cannot express for a referenced schema, and that unsafe
 * calls need the session cookie and the CSRF header together.
 *
 * <p>Identity's per-BC OpenAPI config ({@code <Bc>ApiGroupConfig}, ADR-0011). The API is still one document
 * (no {@code GroupedOpenApi}): this class only customizes it.
 */
@Configuration(proxyBeanMethods = false)
public class IdentityApiGroupConfig {

    @Bean
    OpenApiCustomizer identityFilterEndpoints() {
        return openApi -> {
            openApi.path(
                    "/oauth2/authorization/google",
                    new PathItem()
                            .get(new Operation()
                                    .operationId("loginWithGoogle")
                                    .addTagsItem("login")
                                    .summary("Start the Google login (a browser navigation, not a fetch)")
                                    .description("Redirects to Google. Google returns to /login/oauth2/code/google;"
                                            + " then 302 to /onboarding (no nickname yet) or /, or to"
                                            + " /login?error[=code] on failure.")
                                    .security(List.of())
                                    .responses(new ApiResponses()
                                            .addApiResponse(
                                                    "302", new ApiResponse().description("Redirect to Google")))));
            openApi.getPaths()
                    .forEach((route, path) -> path.readOperationsMap().forEach((method, operation) -> {
                        boolean unsafe = method != PathItem.HttpMethod.GET
                                && method != PathItem.HttpMethod.HEAD
                                && method != PathItem.HttpMethod.OPTIONS;
                        if (route.equals("/api/auth/csrf")) operation.setSecurity(List.of());
                        else if (route.equals("/api/logout"))
                            operation.setSecurity(List.of(
                                    new SecurityRequirement().addList("refresh").addList("xsrf"),
                                    new SecurityRequirement().addList("xsrf")));
                        else if (route.equals("/api/auth/refresh"))
                            operation.setSecurity(List.of(
                                    new SecurityRequirement().addList("refresh").addList("xsrf")));
                        else if (operation.getSecurity() != null
                                && !operation.getSecurity().isEmpty()) {
                            var access = new SecurityRequirement().addList("access");
                            if (unsafe) access.addList("xsrf");
                            boolean temp = (route.equals("/api/me") && method == PathItem.HttpMethod.GET)
                                    || ((route.equals("/api/me/nickname") || route.equals("/api/me/avatar"))
                                            && method == PathItem.HttpMethod.PUT);
                            var temporary = new SecurityRequirement().addList("temp");
                            if (unsafe) temporary.addList("xsrf");
                            operation.setSecurity(temp ? List.of(access, temporary) : List.of(access));
                        }
                        if (route.equals("/api/auth/refresh") || route.equals("/oauth2/authorization/google")) {
                            var limited = operation.getResponses().get("429");
                            if (limited == null) {
                                limited = error("COM-429: rate limit exceeded; wait Retry-After seconds");
                                operation.getResponses().addApiResponse("429", limited);
                            }
                            limited.addHeaderObject(
                                    "Retry-After",
                                    new io.swagger.v3.oas.models.headers.Header()
                                            .required(true)
                                            .description("Seconds until another attempt is allowed")
                                            .schema(new io.swagger.v3.oas.models.media.IntegerSchema()));
                        }
                        if (route.equals("/api/me") && method == PathItem.HttpMethod.GET) {
                            java.util.Objects.requireNonNull(
                                            operation.getResponses().get("200"))
                                    .addHeaderObject(
                                            "X-Loft-Token-Kind",
                                            new io.swagger.v3.oas.models.headers.Header()
                                                    .schema(new io.swagger.v3.oas.models.media.StringSchema()
                                                            ._enum(List.of("TEMP", "ACCESS"))));
                        }
                        if (route.equals("/api/me") && method == PathItem.HttpMethod.GET)
                            java.util.Objects.requireNonNull(
                                            operation.getResponses().get("200"))
                                    .addHeaderObject(
                                            "X-Loft-Access-Expires-At",
                                            new io.swagger.v3.oas.models.headers.Header()
                                                    .description(
                                                            "Verified ACCESS expiry (ISO instant); socket renewal probes skip rotation only while strictly unexpired")
                                                    .schema(new io.swagger.v3.oas.models.media.StringSchema()
                                                            .format("date-time")));
                        if (operation.getResponses().containsKey("401")
                                && !Set.of("/api/auth/refresh", "/api/logout").contains(route)) {
                            operation
                                    .getResponses()
                                    .get("401")
                                    .addHeaderObject(
                                            "X-Loft-Auth-Failure",
                                            new io.swagger.v3.oas.models.headers.Header()
                                                    .description(
                                                            "pre-controller only for ACCESS missing/expired: SEC-901/SEC-903; safe requests may replay once after refresh")
                                                    .schema(new io.swagger.v3.oas.models.media.StringSchema()));
                        }
                        if (route.equals("/api/me/avatar"))
                            operation
                                    .getResponses()
                                    .addApiResponse(
                                            "503",
                                            error(
                                                    "IDN-905: avatar committed but issuance unavailable; TEMP may re-save the same avatar to recover"));
                        if (Set.of(
                                        "/api/auth/csrf",
                                        "/api/auth/refresh",
                                        "/api/logout",
                                        "/api/me/avatar",
                                        "/oauth2/authorization/google")
                                .contains(route)) {
                            operation
                                    .getResponses()
                                    .values()
                                    .forEach(response -> response.addHeaderObject(
                                            "Cache-Control",
                                            new io.swagger.v3.oas.models.headers.Header()
                                                    .schema(new io.swagger.v3.oas.models.media.StringSchema()
                                                            ._default("no-store"))));
                            operation.getResponses().forEach((status, response) -> {
                                if (!status.startsWith("2") && !status.equals("302")) {
                                    response.setContent(new Content()
                                            .addMediaType(
                                                    "application/json",
                                                    new MediaType()
                                                            .schema(new Schema<>()
                                                                    .$ref("#/components/schemas/ErrorResponse"))));
                                    return;
                                }
                                response.addHeaderObject(
                                        "Set-Cookie",
                                        new io.swagger.v3.oas.models.headers.Header()
                                                .description(
                                                        "Auth cookies are HttpOnly, host-only, SameSite=Lax, Path=/; Secure in production. Never return bearer in JSON.")
                                                .schema(new io.swagger.v3.oas.models.media.StringSchema()));
                            });
                        }
                        if (route.equals("/api/logout"))
                            java.util.Objects.requireNonNull(
                                            operation.getResponses().get("401"))
                                    .addHeaderObject(
                                            "Set-Cookie",
                                            new io.swagger.v3.oas.models.headers.Header()
                                                    .description(
                                                            "Invalid/reused bearer still clears browser auth cookies and regenerates CSRF")
                                                    .schema(new io.swagger.v3.oas.models.media.StringSchema()));
                    }));
            // Viewer.nickname / Viewer.avatar: present and either the object or null (null = that onboarding step
            // is not done yet).
            Schema<?> viewer = openApi.getComponents().getSchemas().get("Viewer");
            if (viewer != null && viewer.getProperties() != null) {
                nullableRef(viewer, "nickname", "ViewerNickname");
                nullableRef(viewer, "avatar", "ViewerAvatar");
            }
            // Every other /api call made before onboarding is refused; recorded once for the whole API.
            openApi.getComponents()
                    .addResponses(
                            "OnboardingRequired",
                            error(
                                    "SEC-001: TEMP permits only GET"
                                            + " /api/me and PUT /api/me/nickname and /api/me/avatar; GET /api/auth/csrf is public."
                                            + " POST /api/logout is public CSRF-protected cookie cleanup, not a TEMP permission"));
        };
    }

    private static void nullableRef(Schema<?> owner, String property, String schemaName) {
        Schema<?> current = owner.getProperties().get(property);
        owner.addProperty(
                property,
                new Schema<>()
                        .description(current == null ? null : current.getDescription())
                        .oneOf(List.of(
                                new Schema<>().$ref("#/components/schemas/" + schemaName),
                                new Schema<>().types(Set.of("null")))));
    }

    private static ApiResponse error(String description) {
        return new ApiResponse()
                .description(description)
                .content(new Content()
                        .addMediaType(
                                "application/json",
                                new MediaType().schema(new Schema<>().$ref("#/components/schemas/ErrorResponse"))));
    }
}
