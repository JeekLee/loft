package com.jeeklee.loft.bulletin.api.api;

import com.jeeklee.loft.bulletin.api.response.NoticeListResponse;
import com.jeeklee.loft.shared.ratelimit.RateLimited;
import com.jeeklee.loft.shared.support.security.annotation.CurrentUserId;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.ResponseStatus;

@Tag(name = "bulletin", description = "First-floor bulletin notices")
@SecurityRequirement(name = "session")
public interface NoticeApi {
    String ERROR = "#/components/schemas/ErrorResponse";

    @GetMapping(path = "/api/notices", produces = "application/json")
    @Operation(operationId = "listNotices", summary = "Pinned first, then newest; up to 50 notices and unread status")
    @ApiResponse(
            responseCode = "200",
            description = "Notices and whether any notice was created after the last seen time")
    @ApiResponse(
            responseCode = "401",
            description = "COM-401: session required",
            content = @Content(schema = @Schema(ref = ERROR)))
    @ApiResponse(
            responseCode = "403",
            description = "COM-403: forbidden or missing CSRF; IDN-004: onboarding required",
            content = @Content(schema = @Schema(ref = ERROR)))
    @ApiResponse(
            responseCode = "429",
            description = "COM-429: too many requests; Retry-After header in seconds",
            content = @Content(schema = @Schema(ref = ERROR)))
    @RateLimited(key = "bulletin-list", permits = 60, windowSeconds = 60)
    NoticeListResponse listNotices(@Parameter(hidden = true) @CurrentUserId String callerId);

    @PostMapping("/api/notices/seen")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(operationId = "markNoticesSeen", summary = "Record now as the user's last seen time")
    @ApiResponse(responseCode = "204", description = "Seen time recorded (idempotent)")
    @ApiResponse(
            responseCode = "401",
            description = "COM-401: session required",
            content = @Content(schema = @Schema(ref = ERROR)))
    @ApiResponse(
            responseCode = "403",
            description = "COM-403: forbidden or missing CSRF; IDN-004: onboarding required",
            content = @Content(schema = @Schema(ref = ERROR)))
    @ApiResponse(
            responseCode = "429",
            description = "COM-429: too many requests; Retry-After header in seconds",
            content = @Content(schema = @Schema(ref = ERROR)))
    @RateLimited(key = "bulletin-seen", permits = 30, windowSeconds = 60)
    void markNoticesSeen(@Parameter(hidden = true) @CurrentUserId String callerId);
}
