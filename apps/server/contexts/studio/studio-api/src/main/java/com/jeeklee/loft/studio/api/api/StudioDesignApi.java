package com.jeeklee.loft.studio.api.api;

import com.jeeklee.loft.shared.support.security.annotation.CurrentUserId;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.jspecify.annotations.Nullable;
import org.springframework.web.bind.annotation.*;

@Tag(name = "studio")
@SecurityRequirement(name = "session")
public interface StudioDesignApi {
    record DesignRequest(
            @Schema(
                    requiredMode = Schema.RequiredMode.REQUIRED,
                    allowableValues = {"default", "listening", "recording", "vinyl", "live"})
            @Nullable
            String design) {}

    record DesignResponse(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            String design) {}

    @PutMapping(path = "/api/me/studio/design", produces = "application/json")
    @Operation(
            operationId = "putStudioDesign",
            summary = "Change the owner's active studio design",
            description = "Unknown design: STU-029 (400); not owner: STU-012 (403). Same design is a no-op.")
    @ApiResponse(responseCode = "200", description = "Selected studio design")
    @ApiResponse(
            responseCode = "429",
            description = "STU-031: one change per studio per ten seconds",
            content = @Content(schema = @Schema(ref = "#/components/schemas/ErrorResponse")))
    DesignResponse putStudioDesign(@CurrentUserId String callerId, @RequestBody DesignRequest request);

    @PutMapping(path = "/api/admin/studios/{id}/design", produces = "application/json")
    @Operation(
            operationId = "adminPutStudioDesign",
            summary = "Admin changes a public studio design",
            description = "DB-backed ADMIN required. Allocated studio: STU-030 (409); unknown design: STU-029 (400).")
    @ApiResponse(responseCode = "200", description = "Selected studio design")
    @ApiResponse(
            responseCode = "429",
            description = "STU-031: one change per studio per ten seconds",
            content = @Content(schema = @Schema(ref = "#/components/schemas/ErrorResponse")))
    DesignResponse adminPutStudioDesign(@PathVariable String id, @RequestBody DesignRequest request);
}
