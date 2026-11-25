package com.jeeklee.loft.studio.api.api;

import com.jeeklee.loft.shared.ratelimit.RateLimited;
import com.jeeklee.loft.studio.api.response.StudioInfoResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

@Tag(name = "studio", description = "Studio information for onboarded members")
@SecurityRequirement(name = "session")
public interface StudioInfoApi {
    @GetMapping(path = "/api/studios/{id}", produces = MediaType.APPLICATION_JSON_VALUE)
    @RateLimited(key = "studio-info", permits = 60, windowSeconds = 60)
    @Operation(operationId = "getStudioInfo", summary = "Read an active studio and its current owner")
    @ApiResponse(responseCode = "200", description = "Public or allocated studio information")
    @ApiResponse(
            responseCode = "401",
            description = "COM-401: not logged in",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = MyStudioApi.ERROR)))
    @ApiResponse(
            responseCode = "403",
            description = "IDN-004: onboarding incomplete",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = MyStudioApi.ERROR)))
    @ApiResponse(
            responseCode = "404",
            description = "COM-404: unknown, revoked or returned studio",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = MyStudioApi.ERROR)))
    StudioInfoResponse getStudioInfo(
            @PathVariable String id,
            @com.jeeklee.loft.shared.support.security.annotation.CurrentUserId String callerId);
}
