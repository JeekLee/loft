package com.jeeklee.loft.playback.api;

import com.jeeklee.loft.playback.api.request.DelayRequest;
import com.jeeklee.loft.playback.api.request.HallAddRequest;
import com.jeeklee.loft.playback.api.request.PositionRequest;
import com.jeeklee.loft.playback.api.response.PlaybackItemResponse;
import com.jeeklee.loft.playback.api.response.PlaybackResponse;
import com.jeeklee.loft.playback.application.service.HallPlaylistService;
import com.jeeklee.loft.playback.domain.model.ItemSource;
import java.util.Objects;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

/**
 * {@link AdminHallPlaylistApi}. The security chain has already checked the admin role (session and stored, KI-005);
 * the use case checks it again on the same terms ({@link CurrentActor}).
 */
@RestController
@PlaybackFeature
public class AdminHallPlaylistController implements AdminHallPlaylistApi {

    private final CurrentActor actor;
    private final HallPlaylistService hall;

    public AdminHallPlaylistController(CurrentActor actor, HallPlaylistService hall) {
        this.actor = actor;
        this.hall = hall;
    }

    @Override
    public PlaybackResponse getHallPlaylist() {
        return PlaybackResponse.of(hall.state(actor.get()));
    }

    @Override
    public ResponseEntity<PlaybackItemResponse> addToHallPlaylist(HallAddRequest request) {
        ItemSource source = request.source() == null ? ItemSource.UPLOAD : request.source();
        // @Valid has refused a null uploadId already.
        String uploadId = Objects.requireNonNull(request.uploadId());
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(PlaybackItemResponse.of(hall.add(actor.get(), source, uploadId)));
    }

    @Override
    public ResponseEntity<Void> removeFromHallPlaylist(String itemId) {
        hall.remove(actor.get(), PlaybackIds.item(itemId));
        return ResponseEntity.noContent().build();
    }

    @Override
    public ResponseEntity<Void> moveInHallPlaylist(String itemId, PositionRequest request) {
        hall.move(actor.get(), PlaybackIds.item(itemId), Objects.requireNonNull(request.index()));
        return ResponseEntity.noContent().build();
    }

    @Override
    public ResponseEntity<Void> setHallDelay(DelayRequest request) {
        hall.setDelay(actor.get(), Objects.requireNonNull(request.delayMs()));
        return ResponseEntity.noContent().build();
    }
}
