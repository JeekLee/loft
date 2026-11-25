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
    public SoundCloudResolveResponse resolveStudioSoundCloud(String studioId, String input) {
        return SoundCloudResolveResponse.of(
                soundCloudResolveService.resolve(currentActor.get(), PlaybackIds.studio(studioId), input));
    }

    @Override
    public PlaybackResponse getStudioPlayback(String studioId) {
        return PlaybackResponse.of(queueService.state(currentActor.get(), PlaybackIds.studio(studioId)));
    }

    @Override
    public ResponseEntity<PlaybackItemResponse> addToQueue(String studioId, QueueAddRequest request) {
        ChannelId channel = PlaybackIds.studio(studioId);
        // @Valid has refused a null source already.
        ItemView item = switch (Objects.requireNonNull(request.source())) {
            case SOUNDCLOUD -> {
                if (Boolean.TRUE.equals(request.perform())) {
                    throw ExceptionCreator.create(PlaybackErrorCode.PERFORM_NEEDS_UPLOAD);
                }
                yield queueService.addSoundCloud(
                        currentActor.get(), channel, required(request.url()), request.durationMs());
            }
            case UPLOAD -> {
                String uploadId = required(request.uploadId());
                yield queueService.addUpload(
                        currentActor.get(),
                        channel,
                        PlaybackIds.upload(uploadId),
                        Boolean.TRUE.equals(request.perform()));
            }
        };
        return ResponseEntity.status(HttpStatus.CREATED).body(PlaybackItemResponse.of(item));
    }

    @Override
    public ResponseEntity<Void> removeFromQueue(String studioId, String itemId) {
        queueService.remove(currentActor.get(), PlaybackIds.studio(studioId), PlaybackIds.item(itemId));
        return ResponseEntity.noContent().build();
    }

    @Override
    public ResponseEntity<Void> moveInQueue(String studioId, String itemId, PositionRequest request) {
        queueService.move(
                currentActor.get(),
                PlaybackIds.studio(studioId),
                PlaybackIds.item(itemId),
                Objects.requireNonNull(request.index()));
        return ResponseEntity.noContent().build();
    }

    @Override
    public ResponseEntity<Void> skipPlaying(String studioId, SkipRequest request) {
        queueService.skip(
                currentActor.get(),
                PlaybackIds.studio(studioId),
                PlaybackIds.item(Objects.requireNonNull(request.itemId())));
        return ResponseEntity.noContent().build();
    }

    @Override
    public ResponseEntity<Void> setStudioDelay(String studioId, DelayRequest request) {
        queueService.setDelay(
                currentActor.get(), PlaybackIds.studio(studioId), Objects.requireNonNull(request.delayMs()));
        return ResponseEntity.noContent().build();
    }

    @Override
    public ResponseEntity<Void> setStudioQueuePolicy(String studioId, QueuePolicyRequest request) {
        queueService.setQueuePolicy(
                currentActor.get(), PlaybackIds.studio(studioId), Objects.requireNonNull(request.policy()));
        return ResponseEntity.noContent().build();
    }

    @Override
    public PlaybackMediaResponse getItemMedia(String itemId) {
        return PlaybackMediaResponse.of(playbackMediaService.media(currentActor.get(), PlaybackIds.item(itemId)));
    }

    /** A field the chosen source needs: missing is a malformed body. */
    private static String required(@Nullable String value) {
        if (value == null) {
            throw ExceptionCreator.create(CommonErrorCode.INVALID_REQUEST);
        }
        return value;
    }
}
