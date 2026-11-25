package com.jeeklee.loft.playback.api.api;

import com.jeeklee.loft.playback.api.controller.PlaybackController;
import com.jeeklee.loft.playback.api.request.DelayRequest;
import com.jeeklee.loft.playback.api.request.PositionRequest;
import com.jeeklee.loft.playback.api.request.QueueAddRequest;
import com.jeeklee.loft.playback.api.request.QueuePolicyRequest;
import com.jeeklee.loft.playback.api.request.SkipRequest;
import com.jeeklee.loft.playback.api.response.PlaybackItemResponse;
import com.jeeklee.loft.playback.api.response.PlaybackMediaResponse;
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
 * A studio's queue and synced playback (M5 plan P5; ruling R4: changes over HTTP, the state also over WebSocket).
 * {@link PlaybackController} implements it. Adding needs the caller inside the studio; removing, moving and skipping
 * items follows PlaybackPermissions: public studios keep adder/admin rights, allocated studios follow their queue
 * policy (§4.2.1, M12 ruling R15). Queue policy is allocated-owner-only; delay is the owner's (allocated) or admins'
 * (public). Admins act on public studios from outside. Rate limits: add 10/min, remove·move·skip 30/min together,
 * queue policy 30/min, delay 10/min, media 60/min.
 */
@Tag(name = "playback", description = "Studio queues, synced playback and uploaded items' media")
@SecurityRequirement(name = "session")
public interface PlaybackApi {

    String ERROR = "#/components/schemas/ErrorResponse";

    @GetMapping(path = "/api/studios/{studioId}/playback", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(
            operationId = "getStudioPlayback",
            summary = "The studio's playback state: for people inside, admins and the owner of an allocated studio")
    @ApiResponse(responseCode = "200", description = "The state")
    @ApiResponse(
            responseCode = "401",
            description = "COM-401: not logged in",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    @ApiResponse(
            responseCode = "403",
            description = "PLY-005: not inside the studio",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    @ApiResponse(
            responseCode = "404",
            description = "PLY-010: no such studio",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    PlaybackResponse getStudioPlayback(@CurrentUserId String callerId, @PathVariable String studioId);

    /** Both resolve routes share 20 requests/user/60 seconds; add retains its separate 10/min budget. */
    @GetMapping(path = "/api/studios/{studioId}/queue/soundcloud/resolve", produces = MediaType.APPLICATION_JSON_VALUE)
    @RateLimited(key = "playback-soundcloud-resolve", permits = 20, windowSeconds = 60)
    @Operation(
            operationId = "resolveStudioSoundCloud",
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
            description = "PLY-005: not inside the studio",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    @ApiResponse(
            responseCode = "404",
            description = "PLY-010: no such studio",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    @ApiResponse(
            responseCode = "429",
            description = "COM-429: 20 resolves per user per 60 seconds across studio and hall routes",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    @ApiResponse(
            responseCode = "503",
            description = "PLY-015: SoundCloud could not be reached",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    SoundCloudResolveResponse resolveStudioSoundCloud(
            @CurrentUserId String callerId, @PathVariable String studioId, @RequestParam String input);

    @PostMapping(path = "/api/studios/{studioId}/queue", produces = MediaType.APPLICATION_JSON_VALUE)
    @RateLimited(key = "playback-add", permits = 10, windowSeconds = 60)
    @Operation(
            operationId = "addToQueue",
            summary = "Queue a SoundCloud link or one of the caller's uploads; it starts at once when nothing plays",
            security = @SecurityRequirement(name = "session"))
    @ApiResponse(responseCode = "201", description = "The new item")
    @ApiResponse(
            responseCode = "400",
            description =
                    "PLY-014: invalid or unavailable track; PLY-003: length outside 1 s-20 min (or unknown); PLY-008: perform needs an uploaded mp3; COM-400: malformed body",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    @ApiResponse(
            responseCode = "401",
            description = "COM-401: not logged in",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    @ApiResponse(
            responseCode = "403",
            description = "PLY-005: not inside the studio; COM-403: missing or wrong X-XSRF-TOKEN",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    @ApiResponse(
            responseCode = "404",
            description = "PLY-013: no such upload of the caller; PLY-010: no such studio",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    @ApiResponse(
            responseCode = "409",
            description = "PLY-004: the queue has 50 songs or the caller already has 5 waiting",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    @ApiResponse(
            responseCode = "503",
            description = "PLY-015: SoundCloud could not be reached",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    ResponseEntity<PlaybackItemResponse> addToQueue(
            @CurrentUserId String callerId, @PathVariable String studioId, @Valid @RequestBody QueueAddRequest request);

    @DeleteMapping("/api/studios/{studioId}/queue/{itemId}")
    @RateLimited(key = "playback-modify", permits = 30, windowSeconds = 60)
    @Operation(
            operationId = "removeFromQueue",
            summary = "Remove an item; removing the playing one skips it. Your own song even from outside",
            security = @SecurityRequirement(name = "session"))
    @ApiResponse(responseCode = "204", description = "Removed")
    @ApiResponse(
            responseCode = "401",
            description = "COM-401: not logged in",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    @ApiResponse(
            responseCode = "403",
            description = "PLY-005: not inside; PLY-006: queue permission refused; COM-403: CSRF",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    @ApiResponse(
            responseCode = "404",
            description = "PLY-007: no such item; PLY-010: no such studio",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    ResponseEntity<Void> removeFromQueue(
            @CurrentUserId String callerId, @PathVariable String studioId, @PathVariable String itemId);

    @PutMapping("/api/studios/{studioId}/queue/{itemId}/position")
    @RateLimited(key = "playback-modify", permits = 30, windowSeconds = 60)
    @Operation(
            operationId = "moveInQueue",
            summary = "Move a waiting item to an index of the waiting list (clamped); the playing item cannot move",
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
            description = "PLY-005: not inside; PLY-006: queue permission refused; COM-403: CSRF",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    @ApiResponse(
            responseCode = "404",
            description = "PLY-007: no such waiting item; PLY-010: no such studio",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    ResponseEntity<Void> moveInQueue(
            @CurrentUserId String callerId,
            @PathVariable String studioId,
            @PathVariable String itemId,
            @Valid @RequestBody PositionRequest request);

    @PostMapping("/api/studios/{studioId}/playback/skip")
    @RateLimited(key = "playback-modify", permits = 30, windowSeconds = 60)
    @Operation(
            operationId = "skipPlaying",
            summary = "Skip the playing item, which must still be itemId",
            security = @SecurityRequirement(name = "session"))
    @ApiResponse(responseCode = "204", description = "Skipped: the next item starts")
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
            description = "PLY-005: not inside; PLY-006: queue permission refused; COM-403: CSRF",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    @ApiResponse(
            responseCode = "404",
            description = "PLY-007: that item is no longer playing; PLY-010: no such studio",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    ResponseEntity<Void> skipPlaying(
            @CurrentUserId String callerId, @PathVariable String studioId, @Valid @RequestBody SkipRequest request);

    @PutMapping("/api/studios/{studioId}/playback/delay")
    @RateLimited(key = "playback-delay", permits = 10, windowSeconds = 60)
    @Operation(
            operationId = "setStudioDelay",
            summary =
                    "Set the listener delay D (applies from the next item): the owner, or an admin for a public studio",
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
            description = "PLY-006: not the owner (or an admin for a public studio); COM-403: CSRF",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    @ApiResponse(
            responseCode = "404",
            description = "PLY-010: no such studio",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    ResponseEntity<Void> setStudioDelay(
            @CurrentUserId String callerId, @PathVariable String studioId, @Valid @RequestBody DelayRequest request);

    @PutMapping("/api/studios/{studioId}/playback/queue-policy")
    @RateLimited(key = "playback-queue-policy", permits = 30, windowSeconds = 60)
    @Operation(
            operationId = "setStudioQueuePolicy",
            summary = "Set the queue policy: allocated studio owner only",
            security = @SecurityRequirement(name = "session"))
    @ApiResponse(responseCode = "204", description = "Set")
    @ApiResponse(
            responseCode = "400",
            description = "COM-400: malformed body or unknown policy",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    @ApiResponse(
            responseCode = "401",
            description = "COM-401: not logged in",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    @ApiResponse(
            responseCode = "403",
            description = "PLY-006: not the allocated studio owner; COM-403: CSRF",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    @ApiResponse(
            responseCode = "404",
            description = "PLY-010: no such studio",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    ResponseEntity<Void> setStudioQueuePolicy(
            @CurrentUserId String callerId,
            @PathVariable String studioId,
            @Valid @RequestBody QueuePolicyRequest request);

    @GetMapping(path = "/api/playback/items/{itemId}/media", produces = MediaType.APPLICATION_JSON_VALUE)
    // One per song and a refresh before expiry; the bound stops a looping client from minting read URLs (review P5 M3).
    @RateLimited(key = "playback-media", permits = 60, windowSeconds = 60)
    @Operation(
            operationId = "getItemMedia",
            summary = "An uploaded item's short-lived audio and cover URLs: its channel's audience and admins"
                    + " only (never broadcast)")
    @ApiResponse(responseCode = "200", description = "The media")
    @ApiResponse(
            responseCode = "401",
            description = "COM-401: not logged in",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    @ApiResponse(
            responseCode = "403",
            description = "PLY-005: not in the item's channel",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    @ApiResponse(
            responseCode = "404",
            description = "PLY-007: no such item, a SoundCloud item, or the upload is gone",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = ERROR)))
    PlaybackMediaResponse getItemMedia(@CurrentUserId String callerId, @PathVariable String itemId);
}
