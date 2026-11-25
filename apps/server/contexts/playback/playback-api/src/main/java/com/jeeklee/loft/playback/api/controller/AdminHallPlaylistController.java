package com.jeeklee.loft.playback.api.controller;

import com.jeeklee.loft.playback.api.api.AdminHallPlaylistApi;
import com.jeeklee.loft.playback.api.request.DelayRequest;
import com.jeeklee.loft.playback.api.request.HallAddRequest;
import com.jeeklee.loft.playback.api.request.PositionRequest;
import com.jeeklee.loft.playback.api.response.PlaybackItemResponse;
import com.jeeklee.loft.playback.api.response.PlaybackResponse;
import com.jeeklee.loft.playback.api.response.SoundCloudResolveResponse;
import com.jeeklee.loft.playback.application.service.HallPlaylistService;
import com.jeeklee.loft.playback.application.service.SoundCloudResolveService;
import com.jeeklee.loft.playback.domain.model.channel.ChannelId;
import com.jeeklee.loft.playback.domain.model.channel.ItemSource;
import com.jeeklee.loft.shared.exception.CommonErrorCode;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import com.jeeklee.loft.shared.support.security.annotation.CurrentUserId;
import com.jeeklee.loft.shared.support.security.annotation.RequireAuthority;
import com.jeeklee.loft.shared.support.security.enums.Authority;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

/**
 * {@link AdminHallPlaylistApi}. The security chain has already checked the admin role (session and stored, KI-005);
 * the use case checks it again on the same terms ({@link CurrentActor}).
 */
@RequireAuthority(Authority.ADMIN)
@RestController
@RequiredArgsConstructor
public class AdminHallPlaylistController implements AdminHallPlaylistApi {

    private final CurrentActor currentActor;
    private final HallPlaylistService hallPlaylistService;
    private final SoundCloudResolveService soundCloudResolveService;

    @Override
    public SoundCloudResolveResponse resolveHallSoundCloud(@CurrentUserId String callerId, String input) {
        return SoundCloudResolveResponse.of(
                soundCloudResolveService.resolve(currentActor.get(callerId), ChannelId.HALL, input));
    }

    @Override
    public PlaybackResponse getHallPlaylist(@CurrentUserId String callerId) {
        return PlaybackResponse.of(hallPlaylistService.state(currentActor.get(callerId)));
    }

    @Override
    public ResponseEntity<PlaybackItemResponse> addToHallPlaylist(
            @CurrentUserId String callerId, HallAddRequest request) {
        ItemSource source = request.source() == null ? ItemSource.UPLOAD : request.source();
        var admin = currentActor.get(callerId);
        var item = source == ItemSource.SOUNDCLOUD
                ? hallPlaylistService.addSoundCloud(admin, required(request.url()), request.durationMs())
                : hallPlaylistService.add(admin, PlaybackIds.upload(required(request.uploadId())));
        return ResponseEntity.status(HttpStatus.CREATED).body(PlaybackItemResponse.of(item));
    }

    @Override
    public ResponseEntity<Void> removeFromHallPlaylist(@CurrentUserId String callerId, String itemId) {
        hallPlaylistService.remove(currentActor.get(callerId), PlaybackIds.item(itemId));
        return ResponseEntity.noContent().build();
    }

    @Override
    public ResponseEntity<Void> moveInHallPlaylist(
            @CurrentUserId String callerId, String itemId, PositionRequest request) {
        hallPlaylistService.move(
                currentActor.get(callerId), PlaybackIds.item(itemId), Objects.requireNonNull(request.index()));
        return ResponseEntity.noContent().build();
    }

    @Override
    public ResponseEntity<Void> setHallDelay(@CurrentUserId String callerId, DelayRequest request) {
        hallPlaylistService.setDelay(currentActor.get(callerId), Objects.requireNonNull(request.delayMs()));
        return ResponseEntity.noContent().build();
    }

    private static String required(@org.jspecify.annotations.Nullable String value) {
        if (value == null) {
            throw ExceptionCreator.create(CommonErrorCode.INVALID_REQUEST);
        }
        return value;
    }
}
