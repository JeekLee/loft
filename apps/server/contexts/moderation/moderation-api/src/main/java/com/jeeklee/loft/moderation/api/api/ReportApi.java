package com.jeeklee.loft.moderation.api.api;

import com.jeeklee.loft.moderation.api.request.ReportRequest;
import com.jeeklee.loft.moderation.api.response.ReportFiledResponse;
import com.jeeklee.loft.shared.ratelimit.RateLimited;
import com.jeeklee.loft.shared.support.security.annotation.CurrentUserId;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

/**
 * Reporting a user (ruling R12). The server stores the report with its own context (the target's nickname then, the
 * time, and where both were when known); it is handled by hand. 5 reports per 10 minutes.
 */
@Tag(name = "reports", description = "Reporting other users")
@SecurityRequirement(name = "session")
public interface ReportApi {

    String ERROR = "#/components/schemas/ErrorResponse";

    @PostMapping(
            path = "/api/reports",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    @RateLimited(key = "report", permits = 5, windowSeconds = 600)
    @Operation(
            operationId = "reportUser",
            summary = "Report a user or a door photo",
            security = @SecurityRequirement(name = "session"))
    @ApiResponse(responseCode = "201", description = "Filed")
    @ApiResponse(
            responseCode = "400",
            description =
                    "MOD-004: that is you; MOD-005: OTHER needs a detail; MOD-006: detail over 500 characters;"
                            + " MOD-009: invalid subject; COM-400: malformed body (no target, unknown reason, target not a UUID)",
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
            description = "MOD-002: no such user; MOD-008: no photo, public or ended studio",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    ResponseEntity<ReportFiledResponse> reportUser(
            @Parameter(hidden = true) @CurrentUserId String callerId, @Valid @RequestBody ReportRequest request);
}
