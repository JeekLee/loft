package com.jeeklee.loft.playback.api;

import com.jeeklee.loft.playback.api.request.PositionRequest;
import com.jeeklee.loft.playback.api.request.QueueAddRequest;
import com.jeeklee.loft.playback.api.response.*;
import com.jeeklee.loft.playback.application.service.StudioPlaylistService;
import com.jeeklee.loft.playback.domain.model.ChannelId;
import com.jeeklee.loft.shared.exception.CommonErrorCode;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import java.util.List;
import java.util.Objects;
import java.util.OptionalInt;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

@RestController
@PlaybackFeature
@StudioPlaylistFeature
public class StudioPlaylistController implements StudioPlaylistApi {
    private final CurrentActor actor;
    private final StudioPlaylistService playlists;

    public StudioPlaylistController(CurrentActor actor, StudioPlaylistService playlists) {
        this.actor = actor;
        this.playlists = playlists;
    }

    @Override
    public StudioPlaylistResponse getStudioPlaylist(String studioId) {
        return StudioPlaylistResponse.of(playlists.get(actor.get(), PlaybackIds.studio(studioId)));
    }

    @Override
    public ResponseEntity<PlaybackItemResponse> addToStudioPlaylist(String studioId, QueueAddRequest request) {
        ChannelId channel = PlaybackIds.studio(studioId);
        var caller = actor.get();
        boolean perform = Boolean.TRUE.equals(request.perform());
        var item = switch (Objects.requireNonNull(request.source())) {
            case SOUNDCLOUD ->
                playlists.addSoundCloud(
                        caller,
                        channel,
                        required(request.url()),
                        request.durationMs() == null ? OptionalInt.empty() : OptionalInt.of(request.durationMs()),
                        perform);
            case UPLOAD ->
                playlists.addUpload(caller, channel, PlaybackIds.upload(required(request.uploadId())), perform);
        };
        return ResponseEntity.status(HttpStatus.CREATED).body(PlaybackItemResponse.of(item));
    }

    @Override
    public SoundCloudResolveResponse resolveStudioPlaylistSoundCloud(String studioId, String input) {
        return SoundCloudResolveResponse.of(playlists.resolve(actor.get(), PlaybackIds.studio(studioId), input));
    }

    @Override
    public ResponseEntity<Void> removeFromStudioPlaylist(String studioId, String itemId) {
        playlists.remove(actor.get(), PlaybackIds.studio(studioId), PlaybackIds.item(itemId));
        return ResponseEntity.noContent().build();
    }

    @Override
    public ResponseEntity<Void> moveInStudioPlaylist(String studioId, String itemId, PositionRequest request) {
        playlists.move(
                actor.get(),
                PlaybackIds.studio(studioId),
                PlaybackIds.item(itemId),
                Objects.requireNonNull(request.index()));
        return ResponseEntity.noContent().build();
    }

    @Override
    public List<StudioPlaylistSummaryResponse> getAdminStudioPlaylists() {
        return playlists.summaries(actor.get()).stream()
                .map(s -> new StudioPlaylistSummaryResponse(s.studioId(), s.name(), s.count()))
                .toList();
    }

    private static String required(@Nullable String value) {
        if (value == null) throw ExceptionCreator.create(CommonErrorCode.INVALID_REQUEST);
        return value;
    }
}
