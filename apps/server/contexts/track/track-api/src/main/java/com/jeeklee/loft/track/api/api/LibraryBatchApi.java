package com.jeeklee.loft.track.api.api;

import com.jeeklee.loft.shared.support.security.annotation.CurrentUserId;
import com.jeeklee.loft.track.api.request.LibraryRequests.EnqueueBatch;
import com.jeeklee.loft.track.api.response.LibraryResponses.BatchResult;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

@Tag(name = "Library")
@SecurityRequirement(name = "session")
public interface LibraryBatchApi {
    @PostMapping(value = "/api/library/items/enqueue-batch", produces = "application/json")
    @Operation(operationId = "enqueueLibraryBatch", summary = "Add bag tracks in order, skipping individual failures")
    @ApiResponse(responseCode = "200", description = "Added and skipped tracks")
    @ApiResponse(
            responseCode = "400",
            description = "LIB-011: 1-50 distinct item IDs required",
            content = @Content(schema = @Schema(ref = "#/components/schemas/ErrorResponse")))
    @ApiResponse(
            responseCode = "403",
            description = "PLY-005/006: outside or not a playlist manager",
            content = @Content(schema = @Schema(ref = "#/components/schemas/ErrorResponse")))
    @ApiResponse(
            responseCode = "404",
            description = "PLY-010: unknown studio",
            content = @Content(schema = @Schema(ref = "#/components/schemas/ErrorResponse")))
    BatchResult enqueueBatch(@CurrentUserId String callerId, @Valid @RequestBody EnqueueBatch body);
}
