package com.jeeklee.loft.playback.api;

import com.jeeklee.loft.playback.api.request.DelayRequest;
import com.jeeklee.loft.playback.api.request.HallAddRequest;
import com.jeeklee.loft.playback.api.request.PositionRequest;
import com.jeeklee.loft.playback.api.response.PlaybackItemResponse;
import com.jeeklee.loft.playback.api.response.PlaybackResponse;
import com.jeeklee.loft.playback.api.response.SoundCloudResolveResponse;
import com.jeeklee.loft.playback.application.service.HallPlaylistService;
import com.jeeklee.loft.playback.application.service.SoundCloudResolveService;
import com.jeeklee.loft.playback.domain.model.ChannelId;
import com.jeeklee.loft.playback.domain.model.ItemSource;
import com.jeeklee.loft.shared.exception.CommonErrorCode;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import java.util.Objects;
import java.util.OptionalInt;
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
    private final SoundCloudResolveService resolver;
    private final HallPlaylistService hall;

    public AdminHallPlaylistController(
            CurrentActor actor, HallPlaylistService hall, SoundCloudResolveService resolver) {
        this.actor = actor;
        this.resolver = resolver;
        this.hall = hall;
    }

    @Override
    public SoundCloudResolveResponse resolveHallSoundCloud(String input) {
        return SoundCloudResolveResponse.of(resolver.resolve(actor.get(), ChannelId.HALL, input));
    }

    @Override
    public PlaybackResponse getHallPlaylist() {
        return PlaybackResponse.of(hall.state(actor.get()));
    }

    @Override
    public ResponseEntity<PlaybackItemResponse> addToHallPlaylist(HallAddRequest request) {
        ItemSource source = request.source() == null ? ItemSource.UPLOAD : request.source();
        var admin = actor.get();
        var item = source == ItemSource.SOUNDCLOUD
                ? hall.addSoundCloud(
                        admin,
                        required(request.url()),
                        request.durationMs() == null ? OptionalInt.empty() : OptionalInt.of(request.durationMs()))
                : hall.add(admin, PlaybackIds.upload(required(request.uploadId())));
        return ResponseEntity.status(HttpStatus.CREATED).body(PlaybackItemResponse.of(item));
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

    private static String required(@org.jspecify.annotations.Nullable String value) {
        if (value == null) {
            throw ExceptionCreator.create(CommonErrorCode.INVALID_REQUEST);
        }
        return value;
    }
}
