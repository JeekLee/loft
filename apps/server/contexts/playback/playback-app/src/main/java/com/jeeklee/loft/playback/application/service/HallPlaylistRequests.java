package com.jeeklee.loft.playback.application.service;

import com.jeeklee.loft.playback.application.dto.*;
import com.jeeklee.loft.playback.domain.model.channel.ChannelId;
import com.jeeklee.loft.playback.domain.model.channel.ItemSource;
import com.jeeklee.loft.shared.exception.CommonErrorCode;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * Hall playlist application boundary. The security chain has already checked the admin role (session and stored, KI-005);
 * the use case checks it again on the same terms ({@link PlaybackCaller}).
 */
@Service
@RequiredArgsConstructor
public class HallPlaylistRequests {

    private final PlaybackCaller playbackCaller;
    private final HallPlaylistService hallPlaylistService;
    private final SoundCloudResolveService soundCloudResolveService;

    public SoundCloudResolveService.ResolvedTrack resolveHallSoundCloud(
            String callerId, boolean sessionAdmin, String input) {
        return soundCloudResolveService.resolve(playbackCaller.get(callerId, sessionAdmin), ChannelId.HALL, input);
    }

    public PlaybackDto getHallPlaylist(String callerId, boolean sessionAdmin) {
        return PlaybackDto.of(hallPlaylistService.state(playbackCaller.get(callerId, sessionAdmin)));
    }

    public PlaybackItemDto addToHallPlaylist(String callerId, boolean sessionAdmin, HallAddInput request) {
        ItemSource source = request.source() == null ? ItemSource.UPLOAD : ItemSource.of(request.source());
        var admin = playbackCaller.get(callerId, sessionAdmin);
        var item = source == ItemSource.SOUNDCLOUD
                ? hallPlaylistService.addSoundCloud(admin, required(request.url()), request.durationMs())
                : hallPlaylistService.add(admin, PlaybackIds.upload(required(request.uploadId())));
        return PlaybackItemDto.of(item);
    }

    public void removeFromHallPlaylist(String callerId, boolean sessionAdmin, String itemId) {
        hallPlaylistService.remove(playbackCaller.get(callerId, sessionAdmin), PlaybackIds.item(itemId));
    }

    public void moveInHallPlaylist(String callerId, boolean sessionAdmin, String itemId, PositionInput request) {
        hallPlaylistService.move(
                playbackCaller.get(callerId, sessionAdmin),
                PlaybackIds.item(itemId),
                Objects.requireNonNull(request.index()));
    }

    public void setHallDelay(String callerId, boolean sessionAdmin, DelayInput request) {
        hallPlaylistService.setDelay(
                playbackCaller.get(callerId, sessionAdmin), Objects.requireNonNull(request.delayMs()));
    }

    private static String required(@org.jspecify.annotations.Nullable String value) {
        if (value == null) {
            throw ExceptionCreator.create(CommonErrorCode.INVALID_REQUEST);
        }
        return value;
    }
}
