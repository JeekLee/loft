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
import com.jeeklee.loft.playback.application.dto.ItemView;
import com.jeeklee.loft.playback.application.service.PlaybackMediaService;
import com.jeeklee.loft.playback.application.service.QueueService;
import com.jeeklee.loft.playback.application.service.SoundCloudResolveService;
import com.jeeklee.loft.playback.domain.exception.PlaybackErrorCode;
import com.jeeklee.loft.playback.domain.model.channel.ChannelId;
import com.jeeklee.loft.shared.exception.CommonErrorCode;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import com.jeeklee.loft.shared.support.security.annotation.CurrentUserId;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

/** {@link PlaybackApi}: the caller ({@link CurrentActor}) on a studio's queue and an item's media. */
@RestController
@RequiredArgsConstructor
public class PlaybackController implements PlaybackApi {

    private final CurrentActor currentActor;
    private final QueueService queueService;
    private final PlaybackMediaService playbackMediaService;
    private final SoundCloudResolveService soundCloudResolveService;

    @Override
    public SoundCloudResolveResponse resolveStudioSoundCloud(
            @CurrentUserId String callerId, String studioId, String input) {
        return SoundCloudResolveResponse.of(
                soundCloudResolveService.resolve(currentActor.get(callerId), PlaybackIds.studio(studioId), input));
    }

    @Override
    public PlaybackResponse getStudioPlayback(@CurrentUserId String callerId, String studioId) {
        return PlaybackResponse.of(queueService.state(currentActor.get(callerId), PlaybackIds.studio(studioId)));
    }

    @Override
    public ResponseEntity<PlaybackItemResponse> addToQueue(
            @CurrentUserId String callerId, String studioId, QueueAddRequest request) {
        ChannelId channel = PlaybackIds.studio(studioId);
        // @Valid has refused a null source already.
        ItemView item = switch (Objects.requireNonNull(request.source())) {
            case SOUNDCLOUD -> {
                if (Boolean.TRUE.equals(request.perform())) {
                    throw ExceptionCreator.create(PlaybackErrorCode.PERFORM_NEEDS_UPLOAD);
                }
                yield queueService.addSoundCloud(
                        currentActor.get(callerId), channel, required(request.url()), request.durationMs());
            }
            case UPLOAD -> {
                String uploadId = required(request.uploadId());
                yield queueService.addUpload(
                        currentActor.get(callerId),
                        channel,
                        PlaybackIds.upload(uploadId),
                        Boolean.TRUE.equals(request.perform()));
            }
        };
        return ResponseEntity.status(HttpStatus.CREATED).body(PlaybackItemResponse.of(item));
    }

    @Override
    public ResponseEntity<Void> removeFromQueue(@CurrentUserId String callerId, String studioId, String itemId) {
        queueService.remove(currentActor.get(callerId), PlaybackIds.studio(studioId), PlaybackIds.item(itemId));
        return ResponseEntity.noContent().build();
    }

    @Override
    public ResponseEntity<Void> moveInQueue(
            @CurrentUserId String callerId, String studioId, String itemId, PositionRequest request) {
        queueService.move(
                currentActor.get(callerId),
                PlaybackIds.studio(studioId),
                PlaybackIds.item(itemId),
                Objects.requireNonNull(request.index()));
        return ResponseEntity.noContent().build();
    }

    @Override
    public ResponseEntity<Void> skipPlaying(@CurrentUserId String callerId, String studioId, SkipRequest request) {
        queueService.skip(
                currentActor.get(callerId),
                PlaybackIds.studio(studioId),
                PlaybackIds.item(Objects.requireNonNull(request.itemId())));
        return ResponseEntity.noContent().build();
    }

    @Override
    public ResponseEntity<Void> setStudioDelay(@CurrentUserId String callerId, String studioId, DelayRequest request) {
        queueService.setDelay(
                currentActor.get(callerId), PlaybackIds.studio(studioId), Objects.requireNonNull(request.delayMs()));
        return ResponseEntity.noContent().build();
    }

    @Override
    public ResponseEntity<Void> setStudioQueuePolicy(
            @CurrentUserId String callerId, String studioId, QueuePolicyRequest request) {
        queueService.setQueuePolicy(
                currentActor.get(callerId), PlaybackIds.studio(studioId), Objects.requireNonNull(request.policy()));
        return ResponseEntity.noContent().build();
    }

    @Override
    public PlaybackMediaResponse getItemMedia(@CurrentUserId String callerId, String itemId) {
        return PlaybackMediaResponse.of(
                playbackMediaService.media(currentActor.get(callerId), PlaybackIds.item(itemId)));
    }

    /** A field the chosen source needs: missing is a malformed body. */
    private static String required(@Nullable String value) {
        if (value == null) {
            throw ExceptionCreator.create(CommonErrorCode.INVALID_REQUEST);
        }
        return value;
    }
}
