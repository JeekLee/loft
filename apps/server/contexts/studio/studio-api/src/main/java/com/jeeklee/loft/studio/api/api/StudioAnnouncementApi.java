package com.jeeklee.loft.studio.api.api;

import com.jeeklee.loft.shared.support.security.annotation.CurrentUserId;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.*;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@io.swagger.v3.oas.annotations.responses.ApiResponses({
    @ApiResponse(
            responseCode = "400",
            description = "STU-036 invalid period or STU-037 invalid text",
            content =
                    @io.swagger.v3.oas.annotations.media.Content(
                            schema = @Schema(ref = "#/components/schemas/ErrorResponse"))),
    @ApiResponse(
            responseCode = "403",
            description = "Owner, administrator or room audience required",
            content =
                    @io.swagger.v3.oas.annotations.media.Content(
                            schema = @Schema(ref = "#/components/schemas/ErrorResponse"))),
    @ApiResponse(
            responseCode = "404",
            description = "Studio missing or STU-038 announcement missing",
            content =
                    @io.swagger.v3.oas.annotations.media.Content(
                            schema = @Schema(ref = "#/components/schemas/ErrorResponse"))),
    @ApiResponse(
            responseCode = "409",
            description = "STU-032 public-only; STU-033/034/035 limits; STU-039 stale version",
            content =
                    @io.swagger.v3.oas.annotations.media.Content(
                            schema = @Schema(ref = "#/components/schemas/ErrorResponse")))
})
@Tag(name = "studio")
@SecurityRequirement(name = "session")
public interface StudioAnnouncementApi {
    record AnnouncementCreateRequest(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, minLength = 1, maxLength = 40) @Nullable
            String title,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, maxLength = 300) @Nullable
            String body,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, format = "date") @Nullable
            String startDate,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, format = "date", nullable = true) @Nullable
            String endDate,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            boolean pinned) {}

    record AnnouncementEditRequest(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, minLength = 1, maxLength = 40) @Nullable
            String title,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, maxLength = 300) @Nullable
            String body,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, format = "date") @Nullable
            String startDate,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, format = "date", nullable = true) @Nullable
            String endDate,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            boolean pinned,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) @Nullable
            Long version) {}

    record AnnouncementVersionRequest(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) @Nullable
            Long version) {}

    record AnnouncementItem(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            String id,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            String title,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            String body,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            LocalDate startDate,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true) @Nullable
            LocalDate endDate,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            boolean pinned,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            long version,

            @Schema(
                    requiredMode = Schema.RequiredMode.REQUIRED,
                    allowableValues = {"SCHEDULED", "ACTIVE", "ENDED"})
            String state,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true) @Nullable
            Instant endedAt) {}

    record AnnouncementManagement(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            List<AnnouncementItem> items,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            List<AnnouncementItem> ended) {}

    record AnnouncementVisitor(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            long revision,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            List<AnnouncementItem> items,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true) @Nullable
            Instant nextChangeAt) {}

    record AnnouncementSummary(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            String studioId,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            String name,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            long activeCount) {}

    @GetMapping(path = "/api/me/studio/announcements", produces = "application/json")
    @Operation(
            operationId = "myAnnouncementList",
            summary = "my announcement list",
            description =
                    "STU-032 public-only admin write; STU-033/034/035 limits; STU-036 period; STU-037 text; STU-038 missing; STU-039 version.")
    @ApiResponse(responseCode = "200", description = "Announcement result")
    AnnouncementManagement myAnnouncementList(@CurrentUserId String callerId);

    @PostMapping(path = "/api/me/studio/announcements", produces = "application/json")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(
            operationId = "myAnnouncementCreate",
            summary = "my announcement create",
            description =
                    "STU-032 public-only admin write; STU-033/034/035 limits; STU-036 period; STU-037 text; STU-038 missing; STU-039 version.")
    @ApiResponse(responseCode = "201", description = "Announcement result")
    AnnouncementItem myAnnouncementCreate(
            @CurrentUserId String callerId, @RequestBody AnnouncementCreateRequest request);

    @PutMapping(path = "/api/me/studio/announcements/{id}", produces = "application/json")
    @Operation(
            operationId = "myAnnouncementEdit",
            summary = "my announcement edit",
            description =
                    "STU-032 public-only admin write; STU-033/034/035 limits; STU-036 period; STU-037 text; STU-038 missing; STU-039 version.")
    @ApiResponse(responseCode = "200", description = "Announcement result")
    AnnouncementItem myAnnouncementEdit(
            @CurrentUserId String callerId, @PathVariable String id, @RequestBody AnnouncementEditRequest request);

    @PostMapping(path = "/api/me/studio/announcements/{id}/take-down", produces = "application/json")
    @Operation(
            operationId = "myAnnouncementTakeDown",
            summary = "my announcement takedown",
            description =
                    "STU-032 public-only admin write; STU-033/034/035 limits; STU-036 period; STU-037 text; STU-038 missing; STU-039 version.")
    @ApiResponse(responseCode = "200", description = "Announcement result")
    AnnouncementItem myAnnouncementTakeDown(
            @CurrentUserId String callerId, @PathVariable String id, @RequestBody AnnouncementVersionRequest request);

    @GetMapping(path = "/api/admin/studios/{studioId}/announcements", produces = "application/json")
    @Operation(
            operationId = "adminAnnouncementList",
            summary = "admin announcement list",
            description =
                    "STU-032 public-only admin write; STU-033/034/035 limits; STU-036 period; STU-037 text; STU-038 missing; STU-039 version.")
    @ApiResponse(responseCode = "200", description = "Announcement result")
    AnnouncementManagement adminAnnouncementList(@CurrentUserId String callerId, @PathVariable String studioId);

    @PostMapping(path = "/api/admin/studios/{studioId}/announcements", produces = "application/json")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(
            operationId = "adminAnnouncementCreate",
            summary = "admin announcement create",
            description =
                    "STU-032 public-only admin write; STU-033/034/035 limits; STU-036 period; STU-037 text; STU-038 missing; STU-039 version.")
    @ApiResponse(responseCode = "201", description = "Announcement result")
    AnnouncementItem adminAnnouncementCreate(
            @CurrentUserId String callerId,
            @PathVariable String studioId,
            @RequestBody AnnouncementCreateRequest request);

    @PutMapping(path = "/api/admin/studios/{studioId}/announcements/{id}", produces = "application/json")
    @Operation(
            operationId = "adminAnnouncementEdit",
            summary = "admin announcement edit",
            description =
                    "STU-032 public-only admin write; STU-033/034/035 limits; STU-036 period; STU-037 text; STU-038 missing; STU-039 version.")
    @ApiResponse(responseCode = "200", description = "Announcement result")
    AnnouncementItem adminAnnouncementEdit(
            @CurrentUserId String callerId,
            @PathVariable String studioId,
            @PathVariable String id,
            @RequestBody AnnouncementEditRequest request);

    @PostMapping(path = "/api/admin/studios/{studioId}/announcements/{id}/take-down", produces = "application/json")
    @Operation(
            operationId = "adminAnnouncementTakeDown",
            summary = "admin announcement takedown",
            description =
                    "STU-032 public-only admin write; STU-033/034/035 limits; STU-036 period; STU-037 text; STU-038 missing; STU-039 version.")
    @ApiResponse(responseCode = "200", description = "Announcement result")
    AnnouncementItem adminAnnouncementTakeDown(
            @CurrentUserId String callerId,
            @PathVariable String studioId,
            @PathVariable String id,
            @RequestBody AnnouncementVersionRequest request);

    @GetMapping(path = "/api/admin/studio-announcements", produces = "application/json")
    @Operation(operationId = "adminAnnouncementSummaries", summary = "Public studio active announcement counts")
    @ApiResponse(responseCode = "200", description = "Public studio announcement counts")
    List<AnnouncementSummary> adminAnnouncementSummaries(@CurrentUserId String callerId);

    @GetMapping(path = "/api/studios/{studioId}/announcements", produces = "application/json")
    @Operation(
            operationId = "studioAnnouncements",
            summary = "Read active studio announcements",
            description =
                    "Inside the room, owner anywhere, or admin for PUBLIC. Includes next scheduled start/active end as UTC nextChangeAt, without scheduled content.")
    @ApiResponse(responseCode = "200", description = "Active announcement content and next transition")
    AnnouncementVisitor studioAnnouncements(@CurrentUserId String callerId, @PathVariable String studioId);
}
