package dev.jeeklee.loft.identity.api;

import dev.jeeklee.loft.identity.api.request.NicknameRequest;
import dev.jeeklee.loft.identity.api.response.ViewerResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import java.security.Principal;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;

/**
 * The viewer's own account (plan "REST 계약"). The OpenAPI description lives here and {@link MeController}
 * implements it; the web's TS types are generated from the resulting document. Error bodies are the common
 * {@code ErrorResponse} ({@code dev.jeeklee.loft.api.config.OpenApiConfig} registers the schema).
 *
 * <p>Every call needs the {@code LOFT_SESSION} cookie; {@code PUT}/{@code DELETE} also need the {@code
 * X-XSRF-TOKEN} header equal to the {@code XSRF-TOKEN} cookie (both at once: {@code IdentityOpenApiConfig}
 * documents that requirement, which the annotations can only express as "either"). Before onboarding these are the only {@code
 * /api/**} calls allowed (others: 403 {@code IDN-004}).
 */
@Tag(name = "me", description = "The logged-in user's own account")
@SecurityRequirement(name = "session")
public interface MeOpenApi {

    String ERROR = "#/components/schemas/ErrorResponse";

    @GetMapping(path = "/api/me", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(operationId = "getMe", summary = "The logged-in user (nickname null = not onboarded yet)")
    @ApiResponse(responseCode = "200", description = "The viewer")
    @ApiResponse(
            responseCode = "401",
            description = "COM-401: not logged in, or the account no longer exists",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    ViewerResponse getMe(@Parameter(hidden = true) Principal principal);

    @PutMapping(path = "/api/me/nickname", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(
            operationId = "setNickname",
            summary = "Set (onboarding) or change the nickname",
            description = "A change keeps the current tag when the new name with that tag is free; otherwise the"
                    + " server assigns a random free tag.",
            security = @SecurityRequirement(name = "session"))
    @ApiResponse(responseCode = "200", description = "The viewer with the new nickname")
    @ApiResponse(
            responseCode = "400",
            description = "IDN-001: name format (length, characters); IDN-002: reserved name; COM-400: malformed"
                    + " body (no name)",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    @ApiResponse(
            responseCode = "401",
            description = "COM-401: not logged in",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    @ApiResponse(
            responseCode = "403",
            description = "COM-403: missing or wrong X-XSRF-TOKEN",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    @ApiResponse(
            responseCode = "409",
            description = "IDN-003: all 10,000 tags of this name are taken; COM-409: concurrent change of the same"
                    + " account (or a repeated tag clash), try again",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    ViewerResponse setNickname(
            @Parameter(hidden = true) Principal principal, @Valid @RequestBody NicknameRequest request);

    @DeleteMapping("/api/me")
    @Operation(
            operationId = "deleteMe",
            summary = "Delete the account",
            description = "Irreversible. Ends this session (session cookie cleared) and every other session of the"
                    + " account (other tabs and browsers get 401 at once).",
            security = @SecurityRequirement(name = "session"))
    @ApiResponse(responseCode = "204", description = "Deleted, logged out")
    @ApiResponse(
            responseCode = "401",
            description = "COM-401: not logged in",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    @ApiResponse(
            responseCode = "403",
            description = "COM-403: missing or wrong X-XSRF-TOKEN",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    ResponseEntity<Void> deleteMe(
            @Parameter(hidden = true) Principal principal,
            @Parameter(hidden = true) HttpServletRequest request,
            @Parameter(hidden = true) HttpServletResponse response);
}
