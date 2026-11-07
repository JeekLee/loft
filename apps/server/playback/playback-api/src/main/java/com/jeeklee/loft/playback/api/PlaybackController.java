package com.jeeklee.loft.playback.api;

import com.jeeklee.loft.playback.api.request.DelayRequest;
import com.jeeklee.loft.playback.api.request.PositionRequest;
import com.jeeklee.loft.playback.api.request.QueueAddRequest;
import com.jeeklee.loft.playback.api.request.QueuePolicyRequest;
import com.jeeklee.loft.playback.api.request.SkipRequest;
import com.jeeklee.loft.playback.api.response.PlaybackItemResponse;
import com.jeeklee.loft.playback.api.response.PlaybackMediaResponse;
import com.jeeklee.loft.playback.api.response.PlaybackResponse;
import com.jeeklee.loft.playback.api.response.SoundCloudResolveResponse;
import com.jeeklee.loft.playback.application.service.ItemView;
import com.jeeklee.loft.playback.application.service.PlaybackMediaService;
import com.jeeklee.loft.playback.application.service.QueueService;
import com.jeeklee.loft.playback.application.service.SoundCloudResolveService;
import com.jeeklee.loft.playback.domain.exception.PlaybackErrorCode;
import com.jeeklee.loft.playback.domain.model.ChannelId;
import com.jeeklee.loft.shared.exception.CommonErrorCode;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import java.util.Objects;
import java.util.OptionalInt;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

/** {@link PlaybackApi}: the caller ({@link CurrentActor}) on a studio's queue and an item's media. */
@RestController
@PlaybackFeature
public class PlaybackController implements PlaybackApi {

    private final CurrentActor actor;
    private final SoundCloudResolveService resolver;
    private final QueueService queue;
    private final PlaybackMediaService media;

    public PlaybackController(
            CurrentActor actor, QueueService queue, PlaybackMediaService media, SoundCloudResolveService resolver) {
        this.actor = actor;
        this.resolver = resolver;
        this.queue = queue;
        this.media = media;
    }

    @Override
    public SoundCloudResolveResponse resolveStudioSoundCloud(String studioId, String input) {
        return SoundCloudResolveResponse.of(resolver.resolve(actor.get(), PlaybackIds.studio(studioId), input));
    }

    @Override
    public PlaybackResponse getStudioPlayback(String studioId) {
        return PlaybackResponse.of(queue.state(actor.get(), PlaybackIds.studio(studioId)));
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
                yield queue.addSoundCloud(
                        actor.get(),
                        channel,
                        required(request.url()),
                        request.durationMs() == null ? OptionalInt.empty() : OptionalInt.of(request.durationMs()));
            }
            case UPLOAD -> {
                String uploadId = required(request.uploadId());
                yield queue.addUpload(
                        actor.get(), channel, PlaybackIds.upload(uploadId), Boolean.TRUE.equals(request.perform()));
            }
        };
        return ResponseEntity.status(HttpStatus.CREATED).body(PlaybackItemResponse.of(item));
    }

    @Override
    public ResponseEntity<Void> removeFromQueue(String studioId, String itemId) {
        queue.remove(actor.get(), PlaybackIds.studio(studioId), PlaybackIds.item(itemId));
        return ResponseEntity.noContent().build();
    }

    @Override
    public ResponseEntity<Void> moveInQueue(String studioId, String itemId, PositionRequest request) {
        queue.move(
                actor.get(),
                PlaybackIds.studio(studioId),
                PlaybackIds.item(itemId),
                Objects.requireNonNull(request.index()));
        return ResponseEntity.noContent().build();
    }

    @Override
    public ResponseEntity<Void> skipPlaying(String studioId, SkipRequest request) {
        queue.skip(
                actor.get(), PlaybackIds.studio(studioId), PlaybackIds.item(Objects.requireNonNull(request.itemId())));
        return ResponseEntity.noContent().build();
    }

    @Override
    public ResponseEntity<Void> setStudioDelay(String studioId, DelayRequest request) {
        queue.setDelay(actor.get(), PlaybackIds.studio(studioId), Objects.requireNonNull(request.delayMs()));
        return ResponseEntity.noContent().build();
    }

    @Override
    public ResponseEntity<Void> setStudioQueuePolicy(String studioId, QueuePolicyRequest request) {
        queue.setQueuePolicy(actor.get(), PlaybackIds.studio(studioId), Objects.requireNonNull(request.policy()));
        return ResponseEntity.noContent().build();
    }

    @Override
    public PlaybackMediaResponse getItemMedia(String itemId) {
        return PlaybackMediaResponse.of(media.media(actor.get(), PlaybackIds.item(itemId)));
    }

    /** A field the chosen source needs: missing is a malformed body. */
    private static String required(@Nullable String value) {
        if (value == null) {
            throw ExceptionCreator.create(CommonErrorCode.INVALID_REQUEST);
        }
        return value;
    }
}
