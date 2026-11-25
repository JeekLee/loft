package com.jeeklee.loft.moderation.api.api;

import com.jeeklee.loft.moderation.api.response.ReportPageResponse;
import com.jeeklee.loft.shared.support.security.annotation.CurrentUserId;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.jspecify.annotations.Nullable;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * The report list for service admins (planner contract, ruling R13; drawn by M4's admin page). The caller's role is
 * read from the account on every call (KI-005), so a demoted admin is refused at once.
 */
@Tag(name = "admin", description = "Service admin tools")
@SecurityRequirement(name = "session")
public interface AdminReportApi {

    String ERROR = "#/components/schemas/ErrorResponse";

    @GetMapping(path = "/api/admin/reports", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(operationId = "listReports", summary = "Reports, newest first (keyset pages)")
    @ApiResponse(responseCode = "200", description = "One page")
    @ApiResponse(
            responseCode = "400",
            description = "COM-400: limit outside 1-100; MOD-007: cursor not from a previous page",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    @ApiResponse(
            responseCode = "401",
            description = "COM-401: not logged in",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    @ApiResponse(
            responseCode = "403",
            description = "COM-403: not a service admin; IDN-004: onboarding not complete",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    ReportPageResponse listReports(
            @Parameter(hidden = true) @CurrentUserId String callerId,
            @Parameter(description = "nextCursor of the previous page; omit for the newest")
                    @RequestParam(name = "cursor", required = false)
                    @Nullable
                    String cursor,
            @Parameter(description = "Page size, 1-100 (default 20)")
                    @RequestParam(name = "limit", required = false)
                    @Nullable
                    Integer limit);
}
