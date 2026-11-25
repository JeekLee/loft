package com.jeeklee.loft.studio.api.api;

import com.jeeklee.loft.shared.ratelimit.RateLimited;
import com.jeeklee.loft.shared.support.security.annotation.CurrentUserId;
import com.jeeklee.loft.studio.api.controller.AdminStudioController;
import com.jeeklee.loft.studio.api.request.ReasonRequest;
import com.jeeklee.loft.studio.api.response.AdminStudioApplicationResponse;
import com.jeeklee.loft.studio.api.response.AdminStudioResponse;
import com.jeeklee.loft.studio.api.response.ApproveResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

/**
 * The admin screens' studio calls (M4 plan unit S3, ruling R5: no admin BC). {@link AdminStudioController}
 * implements it. Every call needs an admin: the session's {@code ROLE_ADMIN} and the stored role (the security
 * chain, KI-005); anyone else gets 403 {@code COM-403}.
 */
@Tag(name = "admin-studio", description = "Admin: studio applications and allocated studios")
@SecurityRequirement(name = "session")
public interface AdminStudioApi {

    String ERROR = "#/components/schemas/ErrorResponse";

    @GetMapping(path = "/api/admin/studio-applications", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(operationId = "listStudioApplications", summary = "Pending studio applications, oldest first")
    @ApiResponse(responseCode = "200", description = "Pending applications")
    @ApiResponse(
            responseCode = "401",
            description = "COM-401: not logged in",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    @ApiResponse(
            responseCode = "403",
            description = "COM-403: not an admin",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    List<AdminStudioApplicationResponse> listStudioApplications();

    @PostMapping(path = "/api/admin/studio-applications/{id}/approve", produces = MediaType.APPLICATION_JSON_VALUE)
    @RateLimited(key = "studio-admin", permits = 60, windowSeconds = 60)
    @Operation(
            operationId = "approveStudioApplication",
            summary = "Approve: the studio gets the lowest free slot of the lowest floor (a new floor when all are"
                    + " full)",
            security = @SecurityRequirement(name = "session"))
    @ApiResponse(responseCode = "200", description = "The new studio and where it sits")
    @ApiResponse(
            responseCode = "401",
            description = "COM-401: not logged in",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    @ApiResponse(
            responseCode = "403",
            description = "COM-403: not an admin, or missing or wrong X-XSRF-TOKEN",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    @ApiResponse(
            responseCode = "404",
            description = "COM-404: no such application",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    @ApiResponse(
            responseCode = "409",
            description = "STU-013: the application is not pending; STU-008: the applicant already has a studio",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    ApproveResponse approveStudioApplication(
            @Parameter(hidden = true) @CurrentUserId String callerId, @PathVariable String id);

    @PostMapping("/api/admin/studio-applications/{id}/reject")
    @RateLimited(key = "studio-admin", permits = 60, windowSeconds = 60)
    @Operation(
            operationId = "rejectStudioApplication",
            summary = "Reject with a reason shown to the applicant",
            security = @SecurityRequirement(name = "session"))
    @ApiResponse(responseCode = "204", description = "Rejected")
    @ApiResponse(
            responseCode = "400",
            description = "STU-014: reason; COM-400: malformed body",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    @ApiResponse(
            responseCode = "401",
            description = "COM-401: not logged in",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    @ApiResponse(
            responseCode = "403",
            description = "COM-403: not an admin, or missing or wrong X-XSRF-TOKEN",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    @ApiResponse(
            responseCode = "404",
            description = "COM-404: no such application",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    @ApiResponse(
            responseCode = "409",
            description = "STU-013: the application is not pending",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    ResponseEntity<Void> rejectStudioApplication(
            @Parameter(hidden = true) @CurrentUserId String callerId,
            @PathVariable String id,
            @Valid @RequestBody ReasonRequest request);

    @GetMapping(path = "/api/admin/studios", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(
            operationId = "listAdminStudios",
            summary = "Every active studio (the public ones and every allocated one), by floor then slot")
    @ApiResponse(responseCode = "200", description = "Active studios")
    @ApiResponse(
            responseCode = "401",
            description = "COM-401: not logged in",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    @ApiResponse(
            responseCode = "403",
            description = "COM-403: not an admin",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    List<AdminStudioResponse> listAdminStudios();

    @PostMapping("/api/admin/studios/{id}/revoke")
    @RateLimited(key = "studio-admin", permits = 60, windowSeconds = 60)
    @Operation(
            operationId = "revokeStudio",
            summary = "Take an allocated studio back with a reason shown to the owner (everyone inside is sent out)",
            security = @SecurityRequirement(name = "session"))
    @ApiResponse(responseCode = "204", description = "Revoked")
    @ApiResponse(
            responseCode = "400",
            description = "STU-014: reason; COM-400: malformed body",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    @ApiResponse(
            responseCode = "401",
            description = "COM-401: not logged in",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    @ApiResponse(
            responseCode = "403",
            description = "COM-403: not an admin, or missing or wrong X-XSRF-TOKEN",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    @ApiResponse(
            responseCode = "404",
            description = "COM-404: no such studio",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    @ApiResponse(
            responseCode = "409",
            description = "STU-013: a public studio, or one that has already ended",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    ResponseEntity<Void> revokeStudio(
            @Parameter(hidden = true) @CurrentUserId String callerId,
            @PathVariable String id,
            @Valid @RequestBody ReasonRequest request);
}
