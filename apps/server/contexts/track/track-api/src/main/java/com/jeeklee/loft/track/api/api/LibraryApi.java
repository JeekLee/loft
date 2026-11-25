package com.jeeklee.loft.track.api.api;

import com.jeeklee.loft.shared.ratelimit.RateLimited;
import com.jeeklee.loft.shared.support.security.annotation.CurrentUserId;
import com.jeeklee.loft.track.api.request.LibraryRequests.*;
import com.jeeklee.loft.track.api.response.LibraryResponses.*;
import com.jeeklee.loft.track.application.service.*;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@Tag(name = "Library", description = "Personal bag tracks, folders and memberships")
@SecurityRequirement(name = "session")
@RequestMapping(value = "/api/library", produces = "application/json")
@ApiResponse(
        responseCode = "400",
        description = "Invalid request or SoundCloud track",
        content = @Content(schema = @Schema(ref = "#/components/schemas/ErrorResponse")))
@ApiResponse(
        responseCode = "404",
        description = "Unknown or foreign item/folder",
        content = @Content(schema = @Schema(ref = "#/components/schemas/ErrorResponse")))
@ApiResponse(
        responseCode = "409",
        description = "Library limits or unplayable item",
        content = @Content(schema = @Schema(ref = "#/components/schemas/ErrorResponse")))
@ApiResponse(
        responseCode = "401",
        description = "COM-401: login required",
        content = @Content(schema = @Schema(ref = "#/components/schemas/ErrorResponse")))
@ApiResponse(
        responseCode = "403",
        description = "COM-403: missing CSRF or onboarding incomplete",
        content = @Content(schema = @Schema(ref = "#/components/schemas/ErrorResponse")))
public interface LibraryApi {
    @GetMapping
    @ApiResponse(responseCode = "200", description = "Success")
    @Operation(operationId = "getLibrary", summary = "Read my entire bag")
    Bag get(@CurrentUserId String callerId);

    @PostMapping("/folders")
    @Operation(operationId = "createLibraryFolder", summary = "Create a folder")
    @ApiResponse(responseCode = "201", description = "Created")
    ResponseEntity<Folder> create(@CurrentUserId String callerId, @Valid @RequestBody FolderCreate body);

    @PatchMapping("/folders/{id}")
    @ApiResponse(responseCode = "200", description = "Success")
    @Operation(operationId = "renameLibraryFolder", summary = "Rename a folder")
    Folder rename(@CurrentUserId String callerId, @PathVariable UUID id, @Valid @RequestBody FolderRename body);

    @PostMapping("/folders/{id}/move")
    @ApiResponse(responseCode = "200", description = "Success")
    @Operation(operationId = "moveLibraryFolder", summary = "Move a folder and descendants")
    Folder move(@CurrentUserId String callerId, @PathVariable UUID id, @Valid @RequestBody FolderMove body);

    @DeleteMapping("/folders/{id}")
    @ApiResponse(responseCode = "204", description = "Deleted")
    @Operation(operationId = "deleteLibraryFolder", summary = "Delete a folder tree, retaining tracks")
    @ResponseStatus(org.springframework.http.HttpStatus.NO_CONTENT)
    void deleteFolder(@CurrentUserId String callerId, @PathVariable UUID id);

    @RateLimited(key = "playback-soundcloud-resolve", permits = 20, windowSeconds = 60)
    @ApiResponse(
            responseCode = "503",
            description = "PLY-015: SoundCloud temporarily unavailable",
            content = @Content(schema = @Schema(ref = "#/components/schemas/ErrorResponse")))
    @PostMapping("/soundcloud/resolve")
    @ApiResponse(responseCode = "200", description = "Success")
    @Operation(
            operationId = "resolveLibrarySoundCloud",
            summary = "Resolve a SoundCloud share text or link without a studio")
    Resolved resolve(@CurrentUserId String callerId, @Valid @RequestBody Resolve body);

    @RateLimited(key = "playback-soundcloud-resolve", permits = 20, windowSeconds = 60)
    @ApiResponse(
            responseCode = "503",
            description = "PLY-015: SoundCloud temporarily unavailable",
            content = @Content(schema = @Schema(ref = "#/components/schemas/ErrorResponse")))
    @PostMapping("/items/soundcloud")
    @Operation(
            operationId = "saveLibrarySoundCloud",
            summary = "Save a SoundCloud track, unioning folders on duplicate")
    @ApiResponse(responseCode = "201", description = "New track")
    @ApiResponse(responseCode = "200", description = "Existing track refreshed")
    ResponseEntity<Item> soundcloud(@CurrentUserId String callerId, @Valid @RequestBody SoundCloudSave body);

    @PostMapping("/items/upload")
    @ApiResponse(responseCode = "200", description = "Success")
    @Operation(operationId = "saveLibraryUpload", summary = "Add my automatic upload item to folders")
    Item upload(@CurrentUserId String callerId, @Valid @RequestBody UploadSave body);

    @PutMapping("/items/{id}/folders")
    @ApiResponse(responseCode = "200", description = "Success")
    @Operation(operationId = "replaceLibraryMemberships", summary = "Replace a track's memberships")
    Item folders(@CurrentUserId String callerId, @PathVariable UUID id, @Valid @RequestBody Folders body);

    @DeleteMapping("/items/{id}/folders/{folderId}")
    @ApiResponse(responseCode = "204", description = "Deleted")
    @Operation(operationId = "removeLibraryMembership", summary = "Remove one membership")
    @ResponseStatus(org.springframework.http.HttpStatus.NO_CONTENT)
    void removeMembership(@CurrentUserId String callerId, @PathVariable UUID id, @PathVariable UUID folderId);

    @DeleteMapping("/items/{id}")
    @ApiResponse(responseCode = "204", description = "Deleted")
    @Operation(operationId = "deleteLibraryItem", summary = "Delete a saved SoundCloud item")
    @ResponseStatus(org.springframework.http.HttpStatus.NO_CONTENT)
    void deleteItem(@CurrentUserId String callerId, @PathVariable UUID id);

    @RateLimited(key = "playback-add", permits = 10, windowSeconds = 60)
    @ApiResponse(
            responseCode = "503",
            description = "PLY-015: SoundCloud temporarily unavailable",
            content = @Content(schema = @Schema(ref = "#/components/schemas/ErrorResponse")))
    @PostMapping("/items/{id}/enqueue")
    @Operation(
            operationId = "enqueueLibraryItem",
            summary = "Enqueue through existing playback rules; PLY errors propagate")
    @ApiResponse(responseCode = "201", description = "Queued playback item")
    ResponseEntity<Queued> enqueue(
            @CurrentUserId String callerId, @PathVariable UUID id, @Valid @RequestBody Enqueue body);
}
