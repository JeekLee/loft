package com.jeeklee.loft.studio.api;

import com.jeeklee.loft.shared.ratelimit.RateLimited;
import com.jeeklee.loft.studio.api.request.StudioApplicationRequest;
import com.jeeklee.loft.studio.api.request.StudioLockRequest;
import com.jeeklee.loft.studio.api.request.StudioNameRequest;
import com.jeeklee.loft.studio.api.response.ApplicationCreatedResponse;
import com.jeeklee.loft.studio.api.response.MyStudioResponse;
import com.jeeklee.loft.studio.api.response.MyStudioStateResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.security.Principal;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;

/**
 * The viewer's studio (M4 plan unit S3): their studio, pending application and notices; applying; and the owner's
 * rename, lock, unlock and return. {@link MyStudioController} implements it. Every call needs the session; unsafe
 * calls also the CSRF header (one requirement, {@code IdentityApiGroupConfig}). Behind {@code
 * loft.features.studios} (off: 404).
 */
@Tag(name = "studio", description = "The logged-in user's studio and studio application")
@SecurityRequirement(name = "session")
public interface MyStudioApi {

    String ERROR = "#/components/schemas/ErrorResponse";

    @GetMapping(path = "/api/me/studio", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(
            operationId = "getMyStudio",
            summary = "The viewer's active studio, pending application and unacknowledged notices")
    @ApiResponse(responseCode = "200", description = "The viewer's studio state")
    @ApiResponse(
            responseCode = "401",
            description = "COM-401: not logged in",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    MyStudioStateResponse getMyStudio(@Parameter(hidden = true) Principal principal);

    @PostMapping(path = "/api/studio-applications", produces = MediaType.APPLICATION_JSON_VALUE)
    @RateLimited(key = "studio-apply", permits = 5, windowSeconds = 600)
    @Operation(
            operationId = "applyForStudio",
            summary = "Apply for a studio (an admin approves or rejects it; there is no withdraw)",
            security = @SecurityRequirement(name = "session"))
    @ApiResponse(responseCode = "201", description = "The pending application")
    @ApiResponse(
            responseCode = "400",
            description = "STU-009: name; STU-010: intro; COM-400: malformed body",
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
            description = "STU-008: the viewer already has a studio or a pending application",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    ResponseEntity<ApplicationCreatedResponse> applyForStudio(
            @Parameter(hidden = true) Principal principal, @Valid @RequestBody StudioApplicationRequest request);

    @PostMapping("/api/me/studio/notices/{id}/ack")
    @RateLimited(key = "studio-notice-ack", permits = 30, windowSeconds = 60)
    @Operation(
            operationId = "ackStudioNotice",
            summary = "Acknowledge a notice so it is not shown again (repeating it is fine)",
            security = @SecurityRequirement(name = "session"))
    @ApiResponse(responseCode = "204", description = "Acknowledged")
    @ApiResponse(
            responseCode = "401",
            description = "COM-401: not logged in",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    @ApiResponse(
            responseCode = "403",
            description = "COM-403: missing or wrong X-XSRF-TOKEN",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    @ApiResponse(
            responseCode = "404",
            description = "COM-404: no such notice of the viewer",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    ResponseEntity<Void> ackStudioNotice(@Parameter(hidden = true) Principal principal, @PathVariable String id);

    @PutMapping(path = "/api/me/studio/name", produces = MediaType.APPLICATION_JSON_VALUE)
    @RateLimited(key = "studio-rename", permits = 10, windowSeconds = 60)
    @Operation(
            operationId = "renameMyStudio",
            summary = "Rename the viewer's studio",
            security = @SecurityRequirement(name = "session"))
    @ApiResponse(responseCode = "200", description = "The studio with its new name")
    @ApiResponse(
            responseCode = "400",
            description = "STU-009: name; COM-400: malformed body",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    @ApiResponse(
            responseCode = "401",
            description = "COM-401: not logged in",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    @ApiResponse(
            responseCode = "403",
            description = "STU-012: the viewer has no studio; COM-403: missing or wrong X-XSRF-TOKEN",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    MyStudioResponse renameMyStudio(
            @Parameter(hidden = true) Principal principal, @Valid @RequestBody StudioNameRequest request);

    @PutMapping("/api/me/studio/lock")
    @RateLimited(key = "studio-lock", permits = 10, windowSeconds = 60)
    @Operation(
            operationId = "lockMyStudio",
            summary = "Lock the viewer's studio with a password, or change the password",
            description = "Guests then need the password to enter; the owner never does. People already inside stay.",
            security = @SecurityRequirement(name = "session"))
    @ApiResponse(responseCode = "204", description = "Locked")
    @ApiResponse(
            responseCode = "400",
            description = "STU-011: password; COM-400: malformed body",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    @ApiResponse(
            responseCode = "401",
            description = "COM-401: not logged in",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    @ApiResponse(
            responseCode = "403",
            description = "STU-012: the viewer has no studio; COM-403: missing or wrong X-XSRF-TOKEN",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    ResponseEntity<Void> lockMyStudio(
            @Parameter(hidden = true) Principal principal, @Valid @RequestBody StudioLockRequest request);

    @DeleteMapping("/api/me/studio/lock")
    @RateLimited(key = "studio-lock", permits = 10, windowSeconds = 60)
    @Operation(
            operationId = "unlockMyStudio",
            summary = "Remove the password (unlocking an open studio does nothing)",
            security = @SecurityRequirement(name = "session"))
    @ApiResponse(responseCode = "204", description = "Open")
    @ApiResponse(
            responseCode = "401",
            description = "COM-401: not logged in",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    @ApiResponse(
            responseCode = "403",
            description = "STU-012: the viewer has no studio; COM-403: missing or wrong X-XSRF-TOKEN",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    ResponseEntity<Void> unlockMyStudio(@Parameter(hidden = true) Principal principal);

    @PostMapping("/api/me/studio/return")
    @RateLimited(key = "studio-return", permits = 5, windowSeconds = 60)
    @Operation(
            operationId = "returnMyStudio",
            summary = "Give the viewer's studio back (everyone inside is sent out, the slot is free again)",
            security = @SecurityRequirement(name = "session"))
    @ApiResponse(responseCode = "204", description = "Returned")
    @ApiResponse(
            responseCode = "401",
            description = "COM-401: not logged in",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    @ApiResponse(
            responseCode = "403",
            description = "STU-012: the viewer has no studio; COM-403: missing or wrong X-XSRF-TOKEN",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    ResponseEntity<Void> returnMyStudio(@Parameter(hidden = true) Principal principal);
}
