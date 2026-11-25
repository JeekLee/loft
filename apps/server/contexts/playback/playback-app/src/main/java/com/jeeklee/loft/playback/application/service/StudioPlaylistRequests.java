package com.jeeklee.loft.playback.application.service;

import com.jeeklee.loft.playback.application.dto.*;
import com.jeeklee.loft.playback.domain.model.channel.ChannelId;
import com.jeeklee.loft.playback.domain.model.channel.ItemSource;
import com.jeeklee.loft.shared.exception.CommonErrorCode;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import java.util.List;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class StudioPlaylistRequests {
    private final PlaybackCaller playbackCaller;
    private final StudioPlaylistService studioPlaylistService;

    public StudioPlaylistDto getStudioPlaylist(String callerId, boolean sessionAdmin, String studioId) {
        return StudioPlaylistDto.of(
                studioPlaylistService.get(playbackCaller.get(callerId, sessionAdmin), PlaybackIds.studio(studioId)));
    }

    public PlaybackItemDto addToStudioPlaylist(
            String callerId, boolean sessionAdmin, String studioId, QueueAddInput request) {
        ItemSource source = ItemSource.of(request.source());
        ChannelId channel = PlaybackIds.studio(studioId);
        var caller = playbackCaller.get(callerId, sessionAdmin);
        boolean perform = Boolean.TRUE.equals(request.perform());
        var item = switch (source) {
            case SOUNDCLOUD ->
                studioPlaylistService.addSoundCloud(
                        caller, channel, required(request.url()), request.durationMs(), perform);
            case UPLOAD ->
                studioPlaylistService.addUpload(
                        caller, channel, PlaybackIds.upload(required(request.uploadId())), perform);
        };
        return PlaybackItemDto.of(item);
    }

    public SoundCloudResolveService.ResolvedTrack resolveStudioPlaylistSoundCloud(
            String callerId, boolean sessionAdmin, String studioId, String input) {
        return studioPlaylistService.resolve(
                playbackCaller.get(callerId, sessionAdmin), PlaybackIds.studio(studioId), input);
    }

    public void removeFromStudioPlaylist(String callerId, boolean sessionAdmin, String studioId, String itemId) {
        studioPlaylistService.remove(
                playbackCaller.get(callerId, sessionAdmin), PlaybackIds.studio(studioId), PlaybackIds.item(itemId));
    }

    public void moveInStudioPlaylist(
            String callerId, boolean sessionAdmin, String studioId, String itemId, PositionInput request) {
        studioPlaylistService.move(
                playbackCaller.get(callerId, sessionAdmin),
                PlaybackIds.studio(studioId),
                PlaybackIds.item(itemId),
                Objects.requireNonNull(request.index()));
    }

    public List<StudioPlaylistService.Summary> getAdminStudioPlaylists(String callerId, boolean sessionAdmin) {
        return studioPlaylistService.summaries(playbackCaller.get(callerId, sessionAdmin));
    }

    private static String required(@Nullable String value) {
        if (value == null) throw ExceptionCreator.create(CommonErrorCode.INVALID_REQUEST);
        return value;
    }
}
