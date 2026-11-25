package com.jeeklee.loft.playback.api.controller;

import com.jeeklee.loft.playback.api.api.AdminHallPlaylistApi;
import com.jeeklee.loft.playback.api.request.DelayRequest;
import com.jeeklee.loft.playback.api.request.HallAddRequest;
import com.jeeklee.loft.playback.api.request.PositionRequest;
import com.jeeklee.loft.playback.api.response.PlaybackItemResponse;
import com.jeeklee.loft.playback.api.response.PlaybackResponse;
import com.jeeklee.loft.playback.api.response.SoundCloudResolveResponse;
import com.jeeklee.loft.playback.application.dto.DelayInput;
import com.jeeklee.loft.playback.application.dto.HallAddInput;
import com.jeeklee.loft.playback.application.dto.PositionInput;
import com.jeeklee.loft.playback.application.service.HallPlaylistRequests;
import com.jeeklee.loft.shared.support.security.annotation.CurrentUserId;
import com.jeeklee.loft.shared.support.security.annotation.RequireAuthority;
import com.jeeklee.loft.shared.support.security.enums.Authority;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

/**
 * {@link AdminHallPlaylistApi}. The security chain has already checked the admin role (session and stored, KI-005);
 * the use case checks it again on the same terms (the application caller resolver).
 */
@RequireAuthority(Authority.ADMIN)
@RestController
@RequiredArgsConstructor
public class AdminHallPlaylistController implements AdminHallPlaylistApi {

    private final HallPlaylistRequests hallPlaylistRequests;
    private final HttpServletRequest httpServletRequest;

    @Override
    public SoundCloudResolveResponse resolveHallSoundCloud(@CurrentUserId String callerId, String input) {
        return SoundCloudResolveResponse.of(
                hallPlaylistRequests.resolveHallSoundCloud(callerId, httpServletRequest.isUserInRole("ADMIN"), input));
    }

    @Override
    public PlaybackResponse getHallPlaylist(@CurrentUserId String callerId) {
        return PlaybackResponse.of(
                hallPlaylistRequests.getHallPlaylist(callerId, httpServletRequest.isUserInRole("ADMIN")));
    }

    @Override
    public ResponseEntity<PlaybackItemResponse> addToHallPlaylist(
            @CurrentUserId String callerId, HallAddRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(PlaybackItemResponse.of(hallPlaylistRequests.addToHallPlaylist(
                        callerId,
                        httpServletRequest.isUserInRole("ADMIN"),
                        new HallAddInput(request.source(), request.uploadId(), request.url(), request.durationMs()))));
    }

    @Override
    public ResponseEntity<Void> removeFromHallPlaylist(@CurrentUserId String callerId, String itemId) {
        hallPlaylistRequests.removeFromHallPlaylist(callerId, httpServletRequest.isUserInRole("ADMIN"), itemId);
        return ResponseEntity.noContent().build();
    }

    @Override
    public ResponseEntity<Void> moveInHallPlaylist(
            @CurrentUserId String callerId, String itemId, PositionRequest request) {
        hallPlaylistRequests.moveInHallPlaylist(
                callerId, httpServletRequest.isUserInRole("ADMIN"), itemId, new PositionInput(request.index()));
        return ResponseEntity.noContent().build();
    }

    @Override
    public ResponseEntity<Void> setHallDelay(@CurrentUserId String callerId, DelayRequest request) {
        hallPlaylistRequests.setHallDelay(
                callerId, httpServletRequest.isUserInRole("ADMIN"), new DelayInput(request.delayMs()));
        return ResponseEntity.noContent().build();
    }
}
