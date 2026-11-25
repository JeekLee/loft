package com.jeeklee.loft.bulletin.api.api;

import com.jeeklee.loft.bulletin.api.request.NoticeRequest;
import com.jeeklee.loft.bulletin.api.response.AdminNoticeResponse;
import com.jeeklee.loft.bulletin.api.response.NoticeResponse;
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
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;

@Tag(name = "admin", description = "Service admin tools")
@SecurityRequirement(name = "session")
public interface AdminNoticeApi {
    String ERROR = "#/components/schemas/ErrorResponse";

    @GetMapping(path = "/api/admin/notices", produces = "application/json")
    @Operation(
            operationId = "listAdminNotices",
            summary = "All notices, pinned first then newest, with current author names")
    @ApiResponse(responseCode = "200", description = "All notices")
    @ApiResponse(
            responseCode = "401",
            description = "COM-401: session required",
            content = @Content(schema = @Schema(ref = ERROR)))
    @ApiResponse(
            responseCode = "403",
            description = "COM-403: forbidden or missing CSRF; IDN-004: onboarding required",
            content = @Content(schema = @Schema(ref = ERROR)))
    List<AdminNoticeResponse> listAdminNotices(@Parameter(hidden = true) @CurrentUserId String callerId);

    @PostMapping(path = "/api/admin/notices", consumes = "application/json", produces = "application/json")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(operationId = "createNotice", summary = "Create a notice")
    @ApiResponse(responseCode = "201", description = "Created")
    @ApiResponse(
            responseCode = "400",
            description =
                    "BLT-001: title outside 1–60 code points; BLT-002: body outside 1–2000; COM-400: missing fields",
            content = @Content(schema = @Schema(ref = ERROR)))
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
    @ApiResponse(
            responseCode = "409",
            description = "COM-409: concurrent modification",
            content = @Content(schema = @Schema(ref = ERROR)))
    @RateLimited(key = "bulletin-admin-write", permits = 30, windowSeconds = 60)
    NoticeResponse createNotice(
            @Parameter(hidden = true) @CurrentUserId String callerId, @Valid @RequestBody NoticeRequest request);

    @PutMapping(path = "/api/admin/notices/{id}", consumes = "application/json", produces = "application/json")
    @Operation(operationId = "editNotice", summary = "Edit a notice without changing its creation time")
    @ApiResponse(responseCode = "200", description = "Updated")
    @ApiResponse(
            responseCode = "404",
            description = "COM-404: unknown notice id",
            content = @Content(schema = @Schema(ref = ERROR)))
    @ApiResponse(
            responseCode = "400",
            description =
                    "BLT-001: title outside 1–60 code points; BLT-002: body outside 1–2000; COM-400: missing fields",
            content = @Content(schema = @Schema(ref = ERROR)))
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
    @ApiResponse(
            responseCode = "409",
            description = "COM-409: concurrent modification",
            content = @Content(schema = @Schema(ref = ERROR)))
    @RateLimited(key = "bulletin-admin-write", permits = 30, windowSeconds = 60)
    NoticeResponse editNotice(
            @Parameter(hidden = true) @CurrentUserId String callerId,
            @PathVariable("id") String id,
            @Valid @RequestBody NoticeRequest request);

    @DeleteMapping("/api/admin/notices/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(operationId = "deleteNotice", summary = "Delete a notice")
    @ApiResponse(responseCode = "204", description = "Deleted")
    @ApiResponse(
            responseCode = "404",
            description = "COM-404: unknown notice id",
            content = @Content(schema = @Schema(ref = ERROR)))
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
    @ApiResponse(
            responseCode = "409",
            description = "COM-409: concurrent modification",
            content = @Content(schema = @Schema(ref = ERROR)))
    @RateLimited(key = "bulletin-admin-write", permits = 30, windowSeconds = 60)
    void deleteNotice(@Parameter(hidden = true) @CurrentUserId String callerId, @PathVariable("id") String id);
}
