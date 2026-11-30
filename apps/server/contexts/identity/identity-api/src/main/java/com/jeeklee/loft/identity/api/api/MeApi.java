package com.jeeklee.loft.identity.api.api;

import com.jeeklee.loft.identity.api.controller.MeController;
import com.jeeklee.loft.identity.api.request.AvatarRequest;
import com.jeeklee.loft.identity.api.request.NicknameRequest;
import com.jeeklee.loft.identity.api.response.ViewerResponse;
import com.jeeklee.loft.shared.ratelimit.RateLimited;
import com.jeeklee.loft.shared.support.security.annotation.CurrentUserId;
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
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;

/**
 * The viewer's own account (plan "REST 계약"). The OpenAPI description lives here and {@link MeController}
 * implements it; the web's TS types are generated from the resulting document. Error bodies are the common
 * {@code ErrorResponse} ({@code com.jeeklee.loft.api.config.OpenApiConfig} registers the schema).
 *
 * <p>Every call needs the {@code LOFT_SESSION} cookie; {@code PUT}/{@code DELETE} also need the {@code
 * X-XSRF-TOKEN} header equal to the {@code XSRF-TOKEN} cookie (both at once: {@code IdentityApiGroupConfig}
 * documents that requirement, which the annotations can only express as "either"). Before onboarding (nickname and
 * avatar) these are the only {@code /api/**} calls allowed (others: 403 {@code SEC-001}).
 */
@Tag(name = "me", description = "The logged-in user's own account")
@SecurityRequirement(name = "access")
public interface MeApi {

    String ERROR = "#/components/schemas/ErrorResponse";

    @GetMapping(path = "/api/me", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(operationId = "getMe", summary = "The logged-in user (onboarding = the next missing step, or COMPLETE)")
    @ApiResponse(responseCode = "200", description = "The viewer")
    @ApiResponse(
            responseCode = "401",
            description = "COM-401: not logged in, or the account no longer exists",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    ViewerResponse getMe(@Parameter(hidden = true) @CurrentUserId String callerId);

    @PutMapping(path = "/api/me/nickname", produces = MediaType.APPLICATION_JSON_VALUE)
    @RateLimited(key = "nickname", permits = 5, windowSeconds = 60)
    @Operation(
            operationId = "setNickname",
            summary = "Set (onboarding) or change the nickname",
            description = "A change keeps the current tag when the new name with that tag is free; otherwise the"
                    + " server assigns a random free tag.",
            security = @SecurityRequirement(name = "access"))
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
            @Parameter(hidden = true) @CurrentUserId String callerId, @Valid @RequestBody NicknameRequest request);

    @PutMapping(path = "/api/me/avatar", produces = MediaType.APPLICATION_JSON_VALUE)
    @RateLimited(key = "avatar", permits = 20, windowSeconds = 60)
    @Operation(
            operationId = "setAvatar",
            summary = "Set (onboarding step 2) or change the avatar look",
            description = "One option id per axis of the avatar manifest (assets/art/avatar/avatar-manifest.json)."
                    + " Allowed before onboarding is complete; with a nickname already set it completes"
                    + " onboarding. Setting the same look again changes nothing.",
            security = @SecurityRequirement(name = "access"))
    @ApiResponse(responseCode = "200", description = "The viewer with the new avatar")
    @ApiResponse(
            responseCode = "400",
            description = "IDN-006: an id is not an option of its axis in the manifest; COM-400: malformed body"
                    + " (an axis missing)",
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
            description = "COM-409: concurrent change of the same account, try again",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    ViewerResponse setAvatar(
            @Parameter(hidden = true) @CurrentUserId String callerId, @Valid @RequestBody AvatarRequest request);

    @DeleteMapping("/api/me")
    @Operation(
            operationId = "deleteMe",
            summary = "Delete the account",
            description =
                    "Irreversible. USER ACCESS only; TEMP is forbidden. Clears this browser auth cookies and closes sockets/voice of the"
                            + " account. Existing copied HTTP ACCESS claims remain usable until expiry (900 seconds plus 30-second skew); refresh rejects deleted accounts.",
            security = @SecurityRequirement(name = "access"))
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
            @Parameter(hidden = true) @CurrentUserId String callerId,
            @Parameter(hidden = true) HttpServletRequest request,
            @Parameter(hidden = true) HttpServletResponse response);
}
