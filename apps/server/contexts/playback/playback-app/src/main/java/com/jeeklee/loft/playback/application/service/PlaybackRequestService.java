package com.jeeklee.loft.playback.application.service;

import com.jeeklee.loft.playback.application.dto.*;
import com.jeeklee.loft.playback.application.dto.ItemView;
import com.jeeklee.loft.playback.domain.exception.PlaybackErrorCode;
import com.jeeklee.loft.playback.domain.model.channel.ChannelId;
import com.jeeklee.loft.playback.domain.model.channel.ItemSource;
import com.jeeklee.loft.playback.domain.model.channel.QueuePolicy;
import com.jeeklee.loft.shared.exception.CommonErrorCode;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

/** Playback HTTP use cases: the caller ({@link PlaybackCaller}) on a studio's queue and an item's media. */
@Service
@RequiredArgsConstructor
public class PlaybackRequestService {

    private final PlaybackCaller playbackCaller;
    private final QueueService queueService;
    private final PlaybackMediaService playbackMediaService;
    private final SoundCloudResolveService soundCloudResolveService;

    public SoundCloudResolveService.ResolvedTrack resolveStudioSoundCloud(
            String callerId, boolean sessionAdmin, String studioId, String input) {
        return soundCloudResolveService.resolve(
                playbackCaller.get(callerId, sessionAdmin), PlaybackIds.studio(studioId), input);
    }

    public PlaybackDto getStudioPlayback(String callerId, boolean sessionAdmin, String studioId) {
        return PlaybackDto.of(
                queueService.state(playbackCaller.get(callerId, sessionAdmin), PlaybackIds.studio(studioId)));
    }

    public PlaybackItemDto addToQueue(String callerId, boolean sessionAdmin, String studioId, QueueAddInput request) {
        ItemSource source = ItemSource.of(request.source());
        ChannelId channel = PlaybackIds.studio(studioId);
        // @Valid has refused a null source already.
        ItemView item = switch (source) {
            case SOUNDCLOUD -> {
                if (Boolean.TRUE.equals(request.perform())) {
                    throw ExceptionCreator.create(PlaybackErrorCode.PERFORM_NEEDS_UPLOAD);
                }
                yield queueService.addSoundCloud(
                        playbackCaller.get(callerId, sessionAdmin),
                        channel,
                        required(request.url()),
                        request.durationMs());
            }
            case UPLOAD -> {
                String uploadId = required(request.uploadId());
                yield queueService.addUpload(
                        playbackCaller.get(callerId, sessionAdmin),
                        channel,
                        PlaybackIds.upload(uploadId),
                        Boolean.TRUE.equals(request.perform()));
            }
        };
        return PlaybackItemDto.of(item);
    }

    public void removeFromQueue(String callerId, boolean sessionAdmin, String studioId, String itemId) {
        queueService.remove(
                playbackCaller.get(callerId, sessionAdmin), PlaybackIds.studio(studioId), PlaybackIds.item(itemId));
    }

    public void moveInQueue(
            String callerId, boolean sessionAdmin, String studioId, String itemId, PositionInput request) {
        queueService.move(
                playbackCaller.get(callerId, sessionAdmin),
                PlaybackIds.studio(studioId),
                PlaybackIds.item(itemId),
                Objects.requireNonNull(request.index()));
    }

    public void skipPlaying(String callerId, boolean sessionAdmin, String studioId, SkipInput request) {
        queueService.skip(
                playbackCaller.get(callerId, sessionAdmin),
                PlaybackIds.studio(studioId),
                PlaybackIds.item(Objects.requireNonNull(request.itemId())));
    }

    public void setStudioDelay(String callerId, boolean sessionAdmin, String studioId, DelayInput request) {
        queueService.setDelay(
                playbackCaller.get(callerId, sessionAdmin),
                PlaybackIds.studio(studioId),
                Objects.requireNonNull(request.delayMs()));
    }

    public void setStudioQueuePolicy(String callerId, boolean sessionAdmin, String studioId, QueuePolicyInput request) {
        QueuePolicy policy = QueuePolicy.of(request.policy());
        queueService.setQueuePolicy(playbackCaller.get(callerId, sessionAdmin), PlaybackIds.studio(studioId), policy);
    }

    public com.jeeklee.loft.playback.application.port.MediaUrls.ItemMedia getItemMedia(
            String callerId, boolean sessionAdmin, String itemId) {
        return playbackMediaService.media(playbackCaller.get(callerId, sessionAdmin), PlaybackIds.item(itemId));
    }

    /** A field the chosen source needs: missing is a malformed body. */
    private static String required(@Nullable String value) {
        if (value == null) {
            throw ExceptionCreator.create(CommonErrorCode.INVALID_REQUEST);
        }
        return value;
    }
}
