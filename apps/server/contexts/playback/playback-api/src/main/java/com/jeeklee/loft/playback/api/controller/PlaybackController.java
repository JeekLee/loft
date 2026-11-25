package com.jeeklee.loft.playback.api.controller;

import com.jeeklee.loft.playback.api.api.PlaybackApi;
import com.jeeklee.loft.playback.api.request.DelayRequest;
import com.jeeklee.loft.playback.api.request.PositionRequest;
import com.jeeklee.loft.playback.api.request.QueueAddRequest;
import com.jeeklee.loft.playback.api.request.QueuePolicyRequest;
import com.jeeklee.loft.playback.api.request.SkipRequest;
import com.jeeklee.loft.playback.api.response.PlaybackItemResponse;
import com.jeeklee.loft.playback.api.response.PlaybackMediaResponse;
import com.jeeklee.loft.playback.api.response.PlaybackResponse;
import com.jeeklee.loft.playback.api.response.SoundCloudResolveResponse;
import com.jeeklee.loft.playback.application.dto.DelayInput;
import com.jeeklee.loft.playback.application.dto.PositionInput;
import com.jeeklee.loft.playback.application.dto.QueueAddInput;
import com.jeeklee.loft.playback.application.dto.QueuePolicyInput;
import com.jeeklee.loft.playback.application.dto.SkipInput;
import com.jeeklee.loft.playback.application.service.PlaybackRequestService;
import com.jeeklee.loft.shared.support.security.annotation.CurrentUserId;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

/** {@link PlaybackApi}: the caller (the application caller resolver) on a studio's queue and an item's media. */
@RestController
@RequiredArgsConstructor
public class PlaybackController implements PlaybackApi {

    private final PlaybackRequestService playbackRequestService;
    private final HttpServletRequest httpServletRequest;

    @Override
    public SoundCloudResolveResponse resolveStudioSoundCloud(
            @CurrentUserId String callerId, String studioId, String input) {
        return SoundCloudResolveResponse.of(playbackRequestService.resolveStudioSoundCloud(
                callerId, httpServletRequest.isUserInRole("ADMIN"), studioId, input));
    }

    @Override
    public PlaybackResponse getStudioPlayback(@CurrentUserId String callerId, String studioId) {
        return PlaybackResponse.of(
                playbackRequestService.getStudioPlayback(callerId, httpServletRequest.isUserInRole("ADMIN"), studioId));
    }

    @Override
    public ResponseEntity<PlaybackItemResponse> addToQueue(
            @CurrentUserId String callerId, String studioId, QueueAddRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(PlaybackItemResponse.of(playbackRequestService.addToQueue(
                        callerId,
                        httpServletRequest.isUserInRole("ADMIN"),
                        studioId,
                        new QueueAddInput(
                                request.source(),
                                request.url(),
                                request.durationMs(),
                                request.uploadId(),
                                request.perform()))));
    }

    @Override
    public ResponseEntity<Void> removeFromQueue(@CurrentUserId String callerId, String studioId, String itemId) {
        playbackRequestService.removeFromQueue(callerId, httpServletRequest.isUserInRole("ADMIN"), studioId, itemId);
        return ResponseEntity.noContent().build();
    }

    @Override
    public ResponseEntity<Void> moveInQueue(
            @CurrentUserId String callerId, String studioId, String itemId, PositionRequest request) {
        playbackRequestService.moveInQueue(
                callerId,
                httpServletRequest.isUserInRole("ADMIN"),
                studioId,
                itemId,
                new PositionInput(request.index()));
        return ResponseEntity.noContent().build();
    }

    @Override
    public ResponseEntity<Void> skipPlaying(@CurrentUserId String callerId, String studioId, SkipRequest request) {
        playbackRequestService.skipPlaying(
                callerId, httpServletRequest.isUserInRole("ADMIN"), studioId, new SkipInput(request.itemId()));
        return ResponseEntity.noContent().build();
    }

    @Override
    public ResponseEntity<Void> setStudioDelay(@CurrentUserId String callerId, String studioId, DelayRequest request) {
        playbackRequestService.setStudioDelay(
                callerId, httpServletRequest.isUserInRole("ADMIN"), studioId, new DelayInput(request.delayMs()));
        return ResponseEntity.noContent().build();
    }

    @Override
    public ResponseEntity<Void> setStudioQueuePolicy(
            @CurrentUserId String callerId, String studioId, QueuePolicyRequest request) {
        playbackRequestService.setStudioQueuePolicy(
                callerId, httpServletRequest.isUserInRole("ADMIN"), studioId, new QueuePolicyInput(request.policy()));
        return ResponseEntity.noContent().build();
    }

    @Override
    public PlaybackMediaResponse getItemMedia(@CurrentUserId String callerId, String itemId) {
        return PlaybackMediaResponse.of(
                playbackRequestService.getItemMedia(callerId, httpServletRequest.isUserInRole("ADMIN"), itemId));
    }
}
