package com.jeeklee.loft.social.api.api;

import com.jeeklee.loft.shared.ratelimit.RateLimited;
import com.jeeklee.loft.shared.support.security.annotation.CurrentUserId;
import com.jeeklee.loft.social.api.response.BlockedUserResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;

/**
 * The viewer's block list (rulings R6, R8). A block works both ways in the world: neither hears nor sees the bubbles
 * and emotes of the other; avatars stay visible. Needs a login and finished onboarding (others: 403 {@code IDN-004});
 * {@code PUT}/{@code DELETE} also need the CSRF header. Adding and removing share one budget of 20 calls a minute.
 */
@Tag(name = "blocks", description = "People the logged-in user blocks")
@SecurityRequirement(name = "session")
public interface BlockApi {

    String ERROR = "#/components/schemas/ErrorResponse";

    @GetMapping(path = "/api/me/blocks", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(operationId = "listBlocks", summary = "People I block, newest first (at most 200)")
    @ApiResponse(responseCode = "200", description = "The block list")
    @ApiResponse(
            responseCode = "401",
            description = "COM-401: not logged in",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    @ApiResponse(
            responseCode = "403",
            description = "IDN-004: onboarding not complete",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    List<BlockedUserResponse> listBlocks(@Parameter(hidden = true) @CurrentUserId String callerId);

    @PutMapping("/api/me/blocks/{userId}")
    @RateLimited(key = "block", permits = 20, windowSeconds = 60)
    @Operation(
            operationId = "blockUser",
            summary = "Block a user (idempotent)",
            description = "Blocking someone already blocked changes nothing.",
            security = @SecurityRequirement(name = "session"))
    @ApiResponse(responseCode = "204", description = "Blocked")
    @ApiResponse(
            responseCode = "400",
            description = "MOD-001: that is you; COM-400: userId is not a UUID",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    @ApiResponse(
            responseCode = "401",
            description = "COM-401: not logged in",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    @ApiResponse(
            responseCode = "403",
            description = "COM-403: missing or wrong X-XSRF-TOKEN; IDN-004: onboarding not complete",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    @ApiResponse(
            responseCode = "404",
            description = "MOD-002: no such user (or the account was deleted)",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    @ApiResponse(
            responseCode = "409",
            description = "MOD-003: already blocking 200 people",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    ResponseEntity<Void> blockUser(
            @Parameter(hidden = true) @CurrentUserId String callerId, @PathVariable String userId);

    @DeleteMapping("/api/me/blocks/{userId}")
    @RateLimited(key = "block", permits = 20, windowSeconds = 60)
    @Operation(
            operationId = "unblockUser",
            summary = "Unblock a user (idempotent)",
            description =
                    "Unblocking someone not blocked (or an unknown or deleted id) changes nothing: 204, never 404.",
            security = @SecurityRequirement(name = "session"))
    @ApiResponse(responseCode = "204", description = "Not blocked (any more)")
    @ApiResponse(
            responseCode = "400",
            description = "MOD-001: that is you; COM-400: userId is not a UUID",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    @ApiResponse(
            responseCode = "401",
            description = "COM-401: not logged in",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    @ApiResponse(
            responseCode = "403",
            description = "COM-403: missing or wrong X-XSRF-TOKEN; IDN-004: onboarding not complete",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    ResponseEntity<Void> unblockUser(
            @Parameter(hidden = true) @CurrentUserId String callerId, @PathVariable String userId);
}
