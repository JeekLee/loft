package com.jeeklee.loft.playback.api.controller;

import com.jeeklee.loft.playback.api.api.StudioPlaylistApi;
import com.jeeklee.loft.playback.api.request.PositionRequest;
import com.jeeklee.loft.playback.api.request.QueueAddRequest;
import com.jeeklee.loft.playback.api.response.*;
import com.jeeklee.loft.playback.application.dto.PositionInput;
import com.jeeklee.loft.playback.application.dto.QueueAddInput;
import com.jeeklee.loft.playback.application.service.StudioPlaylistRequests;
import com.jeeklee.loft.shared.support.security.annotation.CurrentUserId;
import com.jeeklee.loft.shared.support.security.annotation.RequireAuthority;
import com.jeeklee.loft.shared.support.security.enums.Authority;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class StudioPlaylistController implements StudioPlaylistApi {
    private final StudioPlaylistRequests studioPlaylistRequests;
    private final HttpServletRequest httpServletRequest;

    @Override
    public StudioPlaylistResponse getStudioPlaylist(@CurrentUserId String callerId, String studioId) {
        return StudioPlaylistResponse.of(
                studioPlaylistRequests.getStudioPlaylist(callerId, httpServletRequest.isUserInRole("ADMIN"), studioId));
    }

    @Override
    public ResponseEntity<PlaybackItemResponse> addToStudioPlaylist(
            @CurrentUserId String callerId, String studioId, QueueAddRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(PlaybackItemResponse.of(studioPlaylistRequests.addToStudioPlaylist(
                        callerId,
                        httpServletRequest.isUserInRole("ADMIN"),
                        studioId,
                        new QueueAddInput(
                                request.source(),
                                request.url(),
                                request.durationMs(),
                                request.uploadId(),
                                request.perform()))));
    }

    @Override
    public SoundCloudResolveResponse resolveStudioPlaylistSoundCloud(
            @CurrentUserId String callerId, String studioId, String input) {
        return SoundCloudResolveResponse.of(studioPlaylistRequests.resolveStudioPlaylistSoundCloud(
                callerId, httpServletRequest.isUserInRole("ADMIN"), studioId, input));
    }

    @Override
    public ResponseEntity<Void> removeFromStudioPlaylist(
            @CurrentUserId String callerId, String studioId, String itemId) {
        studioPlaylistRequests.removeFromStudioPlaylist(
                callerId, httpServletRequest.isUserInRole("ADMIN"), studioId, itemId);
        return ResponseEntity.noContent().build();
    }

    @Override
    public ResponseEntity<Void> moveInStudioPlaylist(
            @CurrentUserId String callerId, String studioId, String itemId, PositionRequest request) {
        studioPlaylistRequests.moveInStudioPlaylist(
                callerId,
                httpServletRequest.isUserInRole("ADMIN"),
                studioId,
                itemId,
                new PositionInput(request.index()));
        return ResponseEntity.noContent().build();
    }

    @Override
    @RequireAuthority(Authority.ADMIN)
    public List<StudioPlaylistSummaryResponse> getAdminStudioPlaylists(@CurrentUserId String callerId) {
        return studioPlaylistRequests
                .getAdminStudioPlaylists(callerId, httpServletRequest.isUserInRole("ADMIN"))
                .stream()
                .map(s -> new StudioPlaylistSummaryResponse(s.studioId(), s.name(), s.count()))
                .toList();
    }
}
