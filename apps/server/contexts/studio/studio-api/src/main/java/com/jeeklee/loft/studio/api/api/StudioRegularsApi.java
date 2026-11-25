package com.jeeklee.loft.studio.api.api;

import com.jeeklee.loft.shared.ratelimit.RateLimited;
import com.jeeklee.loft.shared.support.security.annotation.CurrentUserId;
import com.jeeklee.loft.studio.api.request.StudioRegularRequest;
import com.jeeklee.loft.studio.api.response.StudioRegularsResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@Tag(name = "studio")
@SecurityRequirement(name = "session")
@ApiResponse(
        responseCode = "401",
        description = "COM-401: not logged in",
        content = @Content(schema = @Schema(ref = MyStudioApi.ERROR)))
@ApiResponse(
        responseCode = "403",
        description = "IDN-004: onboarding incomplete; COM-403: CSRF failure on writes",
        content = @Content(schema = @Schema(ref = MyStudioApi.ERROR)))
@ApiResponse(
        responseCode = "409",
        description = "STU-013: no active allocated studio; STU-020: regular cap reached",
        content = @Content(schema = @Schema(ref = MyStudioApi.ERROR)))
@ApiResponse(
        responseCode = "400",
        description = "STU-021: owner self-add; STU-023: provide exactly one valid nickname or userId",
        content = @Content(schema = @Schema(ref = MyStudioApi.ERROR)))
@ApiResponse(
        responseCode = "404",
        description = "STU-022: no member matches",
        content = @Content(schema = @Schema(ref = MyStudioApi.ERROR)))
public interface StudioRegularsApi {
    @ApiResponse(responseCode = "200", description = "Current regulars; deleted accounts omitted")
    @GetMapping("/api/me/studio/regulars")
    @Operation(operationId = "getStudioRegulars", summary = "List regulars of your active allocated studio")
    StudioRegularsResponse getRegulars(@Parameter(hidden = true) @CurrentUserId String callerId);

    @ApiResponse(responseCode = "200", description = "Current regulars; duplicate adds preserve addedAt")
    @PostMapping("/api/me/studio/regulars")
    @Operation(
            operationId = "addStudioRegular",
            summary = "Add by exact NFC name#tag or userId; duplicate adds are idempotent")
    @RateLimited(key = "studio-regulars", permits = 30, windowSeconds = 60)
    StudioRegularsResponse addRegular(
            @Parameter(hidden = true) @CurrentUserId String callerId, @RequestBody StudioRegularRequest request);

    @ApiResponse(responseCode = "204", description = "Removed; absent regulars are idempotent")
    @DeleteMapping("/api/me/studio/regulars/{userId}")
    @Operation(operationId = "removeStudioRegular", summary = "Remove a regular; absent members are idempotent")
    @RateLimited(key = "studio-regulars", permits = 30, windowSeconds = 60)
    ResponseEntity<Void> removeRegular(
            @Parameter(hidden = true) @CurrentUserId String callerId, @PathVariable String userId);
}
