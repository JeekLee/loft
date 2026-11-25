package com.jeeklee.loft.studio.api.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.Instant;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.springframework.web.bind.annotation.*;

@Tag(name = "studio")
@SecurityRequirement(name = "session")
public interface StudioEaselApi {
    record EaselOwner(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            String userId,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            String displayName,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            String tag) {}

    @Schema(name = "StudioEasel")
    record StudioEasel(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            String studioId,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            String name,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            int floor,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            int slot,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true) @Nullable
            String intro,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            EaselOwner owner,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            long photoVersion,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            List<StudioAnnouncementApi.AnnouncementItem> announcements,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true) @Nullable
            Instant nextChangeAt,

            @Schema(
                    requiredMode = Schema.RequiredMode.REQUIRED,
                    description = "Server instant when the response is produced")
            Instant serverNow) {}

    @GetMapping(path = "/api/studios/{studioId}/easel", produces = "application/json")
    @Operation(
            operationId = "studioEasel",
            summary = "Read an allocated studio's door easel",
            description =
                    "Any authenticated member. Active announcements have the room visitor shape and ordering. Requires studio-events; public, unknown and returned studios are 404.")
    @ApiResponse(responseCode = "200", description = "Door introduction, owner, photo version and active announcements")
    @ApiResponse(
            responseCode = "404",
            description = "Feature disabled or active allocated studio missing",
            content =
                    @io.swagger.v3.oas.annotations.media.Content(
                            schema = @Schema(ref = "#/components/schemas/ErrorResponse")))
    StudioEasel studioEasel(@PathVariable String studioId);
}
