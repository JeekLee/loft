package com.jeeklee.loft.playback.api.controller;

import com.jeeklee.loft.playback.api.api.StudioPlaylistApi;
import com.jeeklee.loft.playback.api.request.PositionRequest;
import com.jeeklee.loft.playback.api.request.QueueAddRequest;
import com.jeeklee.loft.playback.api.response.*;
import com.jeeklee.loft.playback.application.service.StudioPlaylistService;
import com.jeeklee.loft.playback.domain.model.channel.ChannelId;
import com.jeeklee.loft.shared.exception.CommonErrorCode;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import com.jeeklee.loft.shared.support.security.annotation.CurrentUserId;
import com.jeeklee.loft.shared.support.security.annotation.RequireAuthority;
import com.jeeklee.loft.shared.support.security.enums.Authority;
import java.util.List;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class StudioPlaylistController implements StudioPlaylistApi {
    private final CurrentActor currentActor;
    private final StudioPlaylistService studioPlaylistService;

    @Override
    public StudioPlaylistResponse getStudioPlaylist(@CurrentUserId String callerId, String studioId) {
        return StudioPlaylistResponse.of(
                studioPlaylistService.get(currentActor.get(callerId), PlaybackIds.studio(studioId)));
    }

    @Override
    public ResponseEntity<PlaybackItemResponse> addToStudioPlaylist(
            @CurrentUserId String callerId, String studioId, QueueAddRequest request) {
        ChannelId channel = PlaybackIds.studio(studioId);
        var caller = currentActor.get(callerId);
        boolean perform = Boolean.TRUE.equals(request.perform());
        var item = switch (Objects.requireNonNull(request.source())) {
            case SOUNDCLOUD ->
                studioPlaylistService.addSoundCloud(
                        caller, channel, required(request.url()), request.durationMs(), perform);
            case UPLOAD ->
                studioPlaylistService.addUpload(
                        caller, channel, PlaybackIds.upload(required(request.uploadId())), perform);
        };
        return ResponseEntity.status(HttpStatus.CREATED).body(PlaybackItemResponse.of(item));
    }

    @Override
    public SoundCloudResolveResponse resolveStudioPlaylistSoundCloud(
            @CurrentUserId String callerId, String studioId, String input) {
        return SoundCloudResolveResponse.of(
                studioPlaylistService.resolve(currentActor.get(callerId), PlaybackIds.studio(studioId), input));
    }

    @Override
    public ResponseEntity<Void> removeFromStudioPlaylist(
            @CurrentUserId String callerId, String studioId, String itemId) {
        studioPlaylistService.remove(
                currentActor.get(callerId), PlaybackIds.studio(studioId), PlaybackIds.item(itemId));
        return ResponseEntity.noContent().build();
    }

    @Override
    public ResponseEntity<Void> moveInStudioPlaylist(
            @CurrentUserId String callerId, String studioId, String itemId, PositionRequest request) {
        studioPlaylistService.move(
                currentActor.get(callerId),
                PlaybackIds.studio(studioId),
                PlaybackIds.item(itemId),
                Objects.requireNonNull(request.index()));
        return ResponseEntity.noContent().build();
    }

    @Override
    @RequireAuthority(Authority.ADMIN)
    public List<StudioPlaylistSummaryResponse> getAdminStudioPlaylists(@CurrentUserId String callerId) {
        return studioPlaylistService.summaries(currentActor.get(callerId)).stream()
                .map(s -> new StudioPlaylistSummaryResponse(s.studioId(), s.name(), s.count()))
                .toList();
    }

    private static String required(@Nullable String value) {
        if (value == null) throw ExceptionCreator.create(CommonErrorCode.INVALID_REQUEST);
        return value;
    }
}
