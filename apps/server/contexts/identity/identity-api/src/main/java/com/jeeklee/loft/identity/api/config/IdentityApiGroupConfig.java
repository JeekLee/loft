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

    private static final SecurityRequirement SESSION_AND_XSRF =
            new SecurityRequirement().addList("session").addList("xsrf");

    @Bean
    OpenApiCustomizer identityFilterEndpoints() {
        return openApi -> {
            openApi.path(
                    "/api/logout",
                    new PathItem()
                            .post(new Operation()
                                    .operationId("logout")
                                    .addTagsItem("me")
                                    .summary("Log out: ends this session and clears the session cookie")
                                    .security(List.of(SESSION_AND_XSRF))
                                    .responses(new ApiResponses()
                                            .addApiResponse(
                                                    "204",
                                                    new ApiResponse()
                                                            .description("Logged out (also when not logged in)"))
                                            .addApiResponse("403", error("COM-403: missing or wrong X-XSRF-TOKEN")))));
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
            // Unsafe calls need the session cookie AND the CSRF header: one requirement object holding both.
            // (@SecurityRequirement annotations would list them as alternatives.)
            openApi.getPaths()
                    .values()
                    .forEach(path -> path.readOperationsMap().forEach((method, operation) -> {
                        if (method != PathItem.HttpMethod.GET
                                && operation.getSecurity() != null
                                && !operation.getSecurity().isEmpty()) {
                            operation.setSecurity(List.of(SESSION_AND_XSRF));
                        }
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
                            error("IDN-004: onboarding is not complete (no nickname or no avatar yet); only GET"
                                    + " /api/me, PUT /api/me/nickname, PUT /api/me/avatar, DELETE /api/me and POST"
                                    + " /api/logout are allowed"));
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
