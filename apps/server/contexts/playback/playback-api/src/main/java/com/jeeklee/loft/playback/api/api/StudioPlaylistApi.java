package com.jeeklee.loft.playback.api.api;

import com.jeeklee.loft.playback.api.request.PositionRequest;
import com.jeeklee.loft.playback.api.request.QueueAddRequest;
import com.jeeklee.loft.playback.api.response.*;
import com.jeeklee.loft.shared.ratelimit.RateLimited;
import com.jeeklee.loft.shared.support.security.annotation.CurrentUserId;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/** Reads: inside or manager; writes: allocated owner or public admin, from anywhere. */
@Tag(name = "playback")
@SecurityRequirement(name = "session")
public interface StudioPlaylistApi {
    @GetMapping("/api/studios/{studioId}/playlist")
    @Operation(operationId = "getStudioPlaylist", summary = "Read the studio default playlist")
    StudioPlaylistResponse getStudioPlaylist(@CurrentUserId String callerId, @PathVariable String studioId);

    @PostMapping("/api/studios/{studioId}/playlist")
    @RateLimited(key = "studio-playlist-add", permits = 10, windowSeconds = 60)
    @Operation(operationId = "addToStudioPlaylist", summary = "Add a SoundCloud track or your own upload")
    @ApiResponse(responseCode = "201", description = "Added")
    ResponseEntity<PlaybackItemResponse> addToStudioPlaylist(
            @CurrentUserId String callerId, @PathVariable String studioId, @Valid @RequestBody QueueAddRequest request);

    @GetMapping("/api/studios/{studioId}/playlist/soundcloud/resolve")
    @RateLimited(key = "playback-soundcloud-resolve", permits = 20, windowSeconds = 60)
    @Operation(
            operationId = "resolveStudioPlaylistSoundCloud",
            summary = "Resolve a default playlist SoundCloud preview")
    SoundCloudResolveResponse resolveStudioPlaylistSoundCloud(
            @CurrentUserId String callerId, @PathVariable String studioId, @RequestParam("url") String input);

    @DeleteMapping("/api/studios/{studioId}/playlist/{itemId}")
    @RateLimited(key = "studio-playlist-modify", permits = 30, windowSeconds = 60)
    @Operation(operationId = "removeFromStudioPlaylist", summary = "Remove a default playlist song")
    @ApiResponse(responseCode = "204", description = "Removed")
    ResponseEntity<Void> removeFromStudioPlaylist(
            @CurrentUserId String callerId, @PathVariable String studioId, @PathVariable String itemId);

    @PutMapping("/api/studios/{studioId}/playlist/{itemId}/position")
    @RateLimited(key = "studio-playlist-modify", permits = 30, windowSeconds = 60)
    @Operation(operationId = "moveInStudioPlaylist", summary = "Reorder within the default playlist")
    @ApiResponse(responseCode = "204", description = "Moved")
    ResponseEntity<Void> moveInStudioPlaylist(
            @CurrentUserId String callerId,
            @PathVariable String studioId,
            @PathVariable String itemId,
            @Valid @RequestBody PositionRequest request);

    @GetMapping("/api/admin/studio-playlists")
    @Operation(
            operationId = "getAdminStudioPlaylists",
            summary = "Public studios with default playlist counts, by name")
    List<StudioPlaylistSummaryResponse> getAdminStudioPlaylists(@CurrentUserId String callerId);
}
