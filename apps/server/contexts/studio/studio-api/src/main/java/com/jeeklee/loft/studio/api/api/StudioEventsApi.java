package com.jeeklee.loft.studio.api.api;

import com.jeeklee.loft.shared.ratelimit.RateLimited;
import com.jeeklee.loft.shared.support.security.annotation.CurrentUserId;
import com.jeeklee.loft.studio.api.request.StudioEventRequests;
import com.jeeklee.loft.studio.api.response.StudioEventResponses;
import io.swagger.v3.oas.annotations.*;
import io.swagger.v3.oas.annotations.media.*;
import io.swagger.v3.oas.annotations.responses.*;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@Tag(name = "Gatherings")
@SecurityRequirement(name = "session")
@RequestMapping(produces = "application/json")
@ApiResponse(
        responseCode = "400",
        description = "GTH-001…005,013…015 text or schedule refused",
        content = @Content(schema = @Schema(ref = "#/components/schemas/ErrorResponse")))
@ApiResponse(
        responseCode = "401",
        description = "COM-401 login required",
        content = @Content(schema = @Schema(ref = "#/components/schemas/ErrorResponse")))
@ApiResponse(
        responseCode = "403",
        description = "COM-403 admin or CSRF; GTH-010,012 ownership or venue",
        content = @Content(schema = @Schema(ref = "#/components/schemas/ErrorResponse")))
@ApiResponse(
        responseCode = "404",
        description = "GTH-009 not found; COM-404 flag off",
        content = @Content(schema = @Schema(ref = "#/components/schemas/ErrorResponse")))
@ApiResponse(
        responseCode = "409",
        description = "GTH-006 cap; GTH-007 overlap; GTH-008 stale; GTH-011 wrong state",
        content = @Content(schema = @Schema(ref = "#/components/schemas/ErrorResponse")))
public interface StudioEventsApi {
    @GetMapping("/api/gatherings")
    @Operation(summary = "publicList")
    @ApiResponse(
            responseCode = "200",
            description = "Gatherings",
            content = @Content(schema = @Schema(implementation = StudioEventResponses.Page.class)))
    @RateLimited(key = "gathering-read", permits = 120, windowSeconds = 60)
    StudioEventResponses.Page publicList(@CurrentUserId String callerId);

    @GetMapping("/api/studios/{studioId}/gatherings")
    @Operation(summary = "studioList")
    @ApiResponse(
            responseCode = "200",
            description = "Gatherings",
            content = @Content(schema = @Schema(implementation = StudioEventResponses.Page.class)))
    @RateLimited(key = "gathering-read", permits = 120, windowSeconds = 60)
    StudioEventResponses.Page studioList(@CurrentUserId String callerId, @PathVariable String studioId);

    @GetMapping("/api/gatherings/{id}")
    @Operation(summary = "one")
    @ApiResponse(
            responseCode = "200",
            content =
                    @Content(
                            schema =
                                    @Schema(
                                            oneOf = {
                                                StudioEventResponses.Item.class,
                                                StudioEventResponses.TakenDown.class
                                            })))
    @RateLimited(key = "gathering-read", permits = 120, windowSeconds = 60)
    Object one(@CurrentUserId String callerId, @PathVariable String id);

    @GetMapping("/api/me/studio/gatherings")
    @Operation(summary = "mine")
    @ApiResponse(
            responseCode = "200",
            description = "Gatherings",
            content = @Content(schema = @Schema(implementation = StudioEventResponses.Page.class)))
    @RateLimited(key = "gathering-read", permits = 120, windowSeconds = 60)
    StudioEventResponses.Page mine(@CurrentUserId String callerId);

    @GetMapping("/api/me/studio/gatherings/past")
    @Operation(summary = "myPast")
    @ApiResponse(
            responseCode = "200",
            description = "Gatherings",
            content = @Content(schema = @Schema(implementation = StudioEventResponses.Page.class)))
    @RateLimited(key = "gathering-read", permits = 120, windowSeconds = 60)
    StudioEventResponses.Page myPast(@CurrentUserId String callerId);

    @PostMapping("/api/me/studio/gatherings")
    @Operation(
            summary = "createMine",
            requestBody =
                    @io.swagger.v3.oas.annotations.parameters.RequestBody(
                            required = true,
                            content = @Content(schema = @Schema(ref = "#/components/schemas/CreateGatheringRequest"))))
    @ApiResponse(
            responseCode = "201",
            description = "Created or idempotently returned",
            content = @Content(schema = @Schema(implementation = StudioEventResponses.Created.class)))
    @ResponseStatus(HttpStatus.CREATED)
    @RateLimited(key = "gathering-write", permits = 30, windowSeconds = 60)
    StudioEventResponses.Created createMine(@CurrentUserId String callerId, @RequestBody StudioEventRequests.Form body);

    @PutMapping("/api/me/studio/gatherings/{id}")
    @Operation(
            summary = "editMine",
            requestBody =
                    @io.swagger.v3.oas.annotations.parameters.RequestBody(
                            required = true,
                            content = @Content(schema = @Schema(ref = "#/components/schemas/EditGatheringRequest"))))
    @ApiResponse(
            responseCode = "200",
            description = "Updated gathering",
            content = @Content(schema = @Schema(implementation = StudioEventResponses.Item.class)))
    @RateLimited(key = "gathering-write", permits = 30, windowSeconds = 60)
    StudioEventResponses.Item editMine(
            @CurrentUserId String callerId, @PathVariable String id, @RequestBody StudioEventRequests.Form body);

    @PostMapping("/api/me/studio/gatherings/{id}/cancel")
    @Operation(summary = "cancelMine")
    @ApiResponse(
            responseCode = "200",
            description = "Updated gathering",
            content = @Content(schema = @Schema(implementation = StudioEventResponses.Item.class)))
    @RateLimited(key = "gathering-write", permits = 30, windowSeconds = 60)
    StudioEventResponses.Item cancelMine(
            @CurrentUserId String callerId, @PathVariable String id, @RequestBody StudioEventRequests.Version body);

    @PostMapping("/api/me/studio/gatherings/{id}/end")
    @Operation(summary = "endMine")
    @ApiResponse(
            responseCode = "200",
            description = "Updated gathering",
            content = @Content(schema = @Schema(implementation = StudioEventResponses.Item.class)))
    @RateLimited(key = "gathering-write", permits = 30, windowSeconds = 60)
    StudioEventResponses.Item endMine(
            @CurrentUserId String callerId, @PathVariable String id, @RequestBody StudioEventRequests.Version body);

    @GetMapping("/api/admin/gatherings/venues")
    @Operation(summary = "venues")
    @ApiResponse(
            responseCode = "200",
            description = "Fixed admin venues",
            content = @Content(schema = @Schema(implementation = StudioEventResponses.Venues.class)))
    @RateLimited(key = "gathering-read", permits = 120, windowSeconds = 60)
    StudioEventResponses.Venues venues(@CurrentUserId String callerId);

    @GetMapping("/api/admin/gatherings")
    @Operation(summary = "adminList")
    @ApiResponse(
            responseCode = "200",
            description = "Gatherings",
            content = @Content(schema = @Schema(implementation = StudioEventResponses.Page.class)))
    @RateLimited(key = "gathering-read", permits = 120, windowSeconds = 60)
    StudioEventResponses.Page adminList(@CurrentUserId String callerId, @RequestParam String venue);

    @GetMapping("/api/admin/gatherings/past")
    @Operation(summary = "adminPast")
    @ApiResponse(
            responseCode = "200",
            description = "Gatherings",
            content = @Content(schema = @Schema(implementation = StudioEventResponses.Page.class)))
    @RateLimited(key = "gathering-read", permits = 120, windowSeconds = 60)
    StudioEventResponses.Page adminPast(@CurrentUserId String callerId, @RequestParam String venue);

    @PostMapping("/api/admin/gatherings")
    @Operation(
            summary = "createAdmin",
            requestBody =
                    @io.swagger.v3.oas.annotations.parameters.RequestBody(
                            required = true,
                            content = @Content(schema = @Schema(ref = "#/components/schemas/CreateGatheringRequest"))))
    @ApiResponse(
            responseCode = "201",
            description = "Created or idempotently returned",
            content = @Content(schema = @Schema(implementation = StudioEventResponses.Created.class)))
    @ResponseStatus(HttpStatus.CREATED)
    @RateLimited(key = "gathering-write", permits = 30, windowSeconds = 60)
    StudioEventResponses.Created createAdmin(
            @CurrentUserId String callerId, @RequestParam String venue, @RequestBody StudioEventRequests.Form body);

    @PutMapping("/api/admin/gatherings/{id}")
    @Operation(
            summary = "editAdmin",
            requestBody =
                    @io.swagger.v3.oas.annotations.parameters.RequestBody(
                            required = true,
                            content = @Content(schema = @Schema(ref = "#/components/schemas/EditGatheringRequest"))))
    @ApiResponse(
            responseCode = "200",
            description = "Updated gathering",
            content = @Content(schema = @Schema(implementation = StudioEventResponses.Item.class)))
    @RateLimited(key = "gathering-write", permits = 30, windowSeconds = 60)
    StudioEventResponses.Item editAdmin(
            @CurrentUserId String callerId, @PathVariable String id, @RequestBody StudioEventRequests.Form body);

    @PostMapping("/api/admin/gatherings/{id}/cancel")
    @Operation(summary = "cancelAdmin")
    @ApiResponse(
            responseCode = "200",
            description = "Updated gathering",
            content = @Content(schema = @Schema(implementation = StudioEventResponses.Item.class)))
    @RateLimited(key = "gathering-write", permits = 30, windowSeconds = 60)
    StudioEventResponses.Item cancelAdmin(
            @CurrentUserId String callerId, @PathVariable String id, @RequestBody StudioEventRequests.Version body);

    @PostMapping("/api/admin/gatherings/{id}/end")
    @Operation(summary = "endAdmin")
    @ApiResponse(
            responseCode = "200",
            description = "Updated gathering",
            content = @Content(schema = @Schema(implementation = StudioEventResponses.Item.class)))
    @RateLimited(key = "gathering-write", permits = 30, windowSeconds = 60)
    StudioEventResponses.Item endAdmin(
            @CurrentUserId String callerId, @PathVariable String id, @RequestBody StudioEventRequests.Version body);

    @GetMapping("/api/admin/studios/{studioId}/gatherings")
    @Operation(summary = "moderation")
    @ApiResponse(
            responseCode = "200",
            description = "Gatherings",
            content = @Content(schema = @Schema(implementation = StudioEventResponses.Page.class)))
    @RateLimited(key = "gathering-read", permits = 120, windowSeconds = 60)
    StudioEventResponses.Page moderation(@CurrentUserId String callerId, @PathVariable String studioId);

    @PostMapping("/api/admin/gatherings/{id}/takedown")
    @Operation(summary = "takedown")
    @ApiResponse(
            responseCode = "200",
            description = "Updated gathering",
            content = @Content(schema = @Schema(implementation = StudioEventResponses.Item.class)))
    @RateLimited(key = "gathering-write", permits = 30, windowSeconds = 60)
    StudioEventResponses.Item takedown(
            @CurrentUserId String callerId, @PathVariable String id, @RequestBody StudioEventRequests.Version body);

    @GetMapping("/api/admin/gatherings/counts")
    @Operation(summary = "counts")
    @ApiResponse(responseCode = "200", description = "Active gathering counts by studio")
    @RateLimited(key = "gathering-read", permits = 120, windowSeconds = 60)
    Map<String, Long> counts(@CurrentUserId String callerId);
}
