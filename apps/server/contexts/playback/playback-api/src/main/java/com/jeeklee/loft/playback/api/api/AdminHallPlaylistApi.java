package com.jeeklee.loft.playback.api.api;

import com.jeeklee.loft.playback.api.controller.AdminHallPlaylistController;
import com.jeeklee.loft.playback.api.request.DelayRequest;
import com.jeeklee.loft.playback.api.request.HallAddRequest;
import com.jeeklee.loft.playback.api.request.PositionRequest;
import com.jeeklee.loft.playback.api.response.PlaybackItemResponse;
import com.jeeklee.loft.playback.api.response.PlaybackResponse;
import com.jeeklee.loft.playback.api.response.SoundCloudResolveResponse;
import com.jeeklee.loft.shared.ratelimit.RateLimited;
import com.jeeklee.loft.shared.support.security.annotation.CurrentUserId;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * The ground-floor hall's playlist (channel {@code hall}, ruling R11): SoundCloud links and the admin's own uploaded mp3s, looping.
 * {@link AdminHallPlaylistController} implements it. Every call needs an admin: the session's {@code ROLE_ADMIN} and
 * the stored role (the security chain, KI-005); anyone else gets 403 {@code COM-403}. Rate limits as for studio queues.
 */
@Tag(name = "admin-playback", description = "Admin: the ground-floor hall playlist")
@SecurityRequirement(name = "session")
public interface AdminHallPlaylistApi {

    String ERROR = "#/components/schemas/ErrorResponse";

    @GetMapping(path = "/api/admin/hall-playlist", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(operationId = "getHallPlaylist", summary = "The hall's playback state (channelId hall)")
    @ApiResponse(responseCode = "200", description = "The state")
    @ApiResponse(
            responseCode = "401",
            description = "COM-401: not logged in",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    @ApiResponse(
            responseCode = "403",
            description = "COM-403: not an admin",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    PlaybackResponse getHallPlaylist(@CurrentUserId String callerId);

    /** Both resolve routes share 20 requests/user/60 seconds; add retains its separate 10/min budget. */
    @GetMapping(path = "/api/admin/hall-playlist/soundcloud/resolve", produces = MediaType.APPLICATION_JSON_VALUE)
    @RateLimited(key = "playback-soundcloud-resolve", permits = 20, windowSeconds = 60)
    @Operation(
            operationId = "resolveHallSoundCloud",
            summary = "Resolve SoundCloud share text to a canonical public track before widget preview")
    @ApiResponse(responseCode = "200", description = "Canonical permalink, title and nullable artwork")
    @ApiResponse(
            responseCode = "400",
            description = "PLY-014: invalid or unavailable public track; input bounded to 2048 characters like add",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    @ApiResponse(
            responseCode = "401",
            description = "COM-401: not logged in",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    @ApiResponse(
            responseCode = "403",
            description = "COM-403: not an admin",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    @ApiResponse(
            responseCode = "429",
            description = "COM-429: 20 resolves per user per 60 seconds across studio and hall routes",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    @ApiResponse(
            responseCode = "503",
            description = "PLY-015: SoundCloud could not be reached",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    SoundCloudResolveResponse resolveHallSoundCloud(@CurrentUserId String callerId, @RequestParam String input);

    @PostMapping(path = "/api/admin/hall-playlist", produces = MediaType.APPLICATION_JSON_VALUE)
    @RateLimited(key = "playback-add", permits = 10, windowSeconds = 60)
    @Operation(
            operationId = "addToHallPlaylist",
            summary = "Append a SoundCloud link or an admin upload to the hall playlist",
            security = @SecurityRequirement(name = "session"))
    @ApiResponse(responseCode = "201", description = "The new item")
    @ApiResponse(
            responseCode = "400",
            description = "PLY-014: invalid or unavailable track; PLY-003: invalid length; COM-400: malformed body",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    @ApiResponse(
            responseCode = "401",
            description = "COM-401: not logged in",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    @ApiResponse(
            responseCode = "403",
            description = "COM-403: not an admin, or missing or wrong X-XSRF-TOKEN",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    @ApiResponse(
            responseCode = "404",
            description = "PLY-013: no such upload of the caller",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    @ApiResponse(
            responseCode = "409",
            description = "PLY-004: the playlist has 50 songs",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    ResponseEntity<PlaybackItemResponse> addToHallPlaylist(
            @CurrentUserId String callerId, @Valid @RequestBody HallAddRequest request);

    @DeleteMapping("/api/admin/hall-playlist/{itemId}")
    @RateLimited(key = "playback-modify", permits = 30, windowSeconds = 60)
    @Operation(
            operationId = "removeFromHallPlaylist",
            summary = "Remove an item; removing the playing one plays the next",
            security = @SecurityRequirement(name = "session"))
    @ApiResponse(responseCode = "204", description = "Removed")
    @ApiResponse(
            responseCode = "401",
            description = "COM-401: not logged in",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    @ApiResponse(
            responseCode = "403",
            description = "COM-403: not an admin, or missing or wrong X-XSRF-TOKEN",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    @ApiResponse(
            responseCode = "404",
            description = "PLY-007: no such item",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    ResponseEntity<Void> removeFromHallPlaylist(@CurrentUserId String callerId, @PathVariable String itemId);

    @PutMapping("/api/admin/hall-playlist/{itemId}/position")
    @RateLimited(key = "playback-modify", permits = 30, windowSeconds = 60)
    @Operation(
            operationId = "moveInHallPlaylist",
            summary = "Move an item to an index of the playlist (clamped)",
            security = @SecurityRequirement(name = "session"))
    @ApiResponse(responseCode = "204", description = "Moved")
    @ApiResponse(
            responseCode = "400",
            description = "COM-400: malformed body",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    @ApiResponse(
            responseCode = "401",
            description = "COM-401: not logged in",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    @ApiResponse(
            responseCode = "403",
            description = "COM-403: not an admin, or missing or wrong X-XSRF-TOKEN",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    @ApiResponse(
            responseCode = "404",
            description = "PLY-007: no such item",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    ResponseEntity<Void> moveInHallPlaylist(
            @CurrentUserId String callerId, @PathVariable String itemId, @Valid @RequestBody PositionRequest request);

    @PutMapping("/api/admin/hall-playlist/delay")
    @RateLimited(key = "playback-delay", permits = 10, windowSeconds = 60)
    @Operation(
            operationId = "setHallDelay",
            summary = "Set the hall's listener delay D (applies from the next item)",
            security = @SecurityRequirement(name = "session"))
    @ApiResponse(responseCode = "204", description = "Set")
    @ApiResponse(
            responseCode = "400",
            description = "PLY-009: outside 400-1500 ms in steps of 50; COM-400: malformed body",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    @ApiResponse(
            responseCode = "401",
            description = "COM-401: not logged in",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    @ApiResponse(
            responseCode = "403",
            description = "COM-403: not an admin, or missing or wrong X-XSRF-TOKEN",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    ResponseEntity<Void> setHallDelay(@CurrentUserId String callerId, @Valid @RequestBody DelayRequest request);
}
