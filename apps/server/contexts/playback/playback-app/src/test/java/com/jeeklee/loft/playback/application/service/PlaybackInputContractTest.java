package com.jeeklee.loft.playback.application.service;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.jeeklee.loft.playback.application.dto.*;
import com.jeeklee.loft.playback.domain.model.channel.*;
import com.jeeklee.loft.shared.exception.AbstractException;
import org.junit.jupiter.api.Test;

class PlaybackInputContractTest {
    private static void error(Runnable operation, int status, String code) {
        assertThatThrownBy(operation::run).isInstanceOfSatisfying(AbstractException.class, e -> {
            assertThat(e.errorCode().getType().status()).isEqualTo(status);
            assertThat(e.errorCode().getCode()).isEqualTo(code);
        });
    }

    @Test
    void malformedIdsRetainTheirExactErrors() {
        error(() -> PlaybackIds.studio("bad/id"), 404, "PLY-010");
        error(() -> PlaybackIds.item("bad"), 404, "PLY-007");
        error(() -> PlaybackIds.upload("bad"), 404, "PLY-013");
        error(() -> new PlaybackCaller(mock(PlaybackActors.class)).get("bad", false), 401, "COM-401");
    }

    @Test
    void everyMovedIdEntryPointRetainsItsExactError() {
        var caller = mock(PlaybackCaller.class);
        var queue = new PlaybackRequestService(
                caller,
                mock(QueueService.class),
                mock(PlaybackMediaService.class),
                mock(SoundCloudResolveService.class));
        var playlist = new StudioPlaylistRequests(caller, mock(StudioPlaylistService.class));
        var hall =
                new HallPlaylistRequests(caller, mock(HallPlaylistService.class), mock(SoundCloudResolveService.class));
        String valid = "0190a000-0000-7000-8000-0000000000aa";
        var upload = new QueueAddInput("UPLOAD", null, null, valid, false);
        java.util.List<Runnable> studios = java.util.List.of(
                () -> queue.resolveStudioSoundCloud(valid, false, "bad/id", "url"),
                () -> queue.getStudioPlayback(valid, false, "bad/id"),
                () -> queue.addToQueue(valid, false, "bad/id", upload),
                () -> queue.removeFromQueue(valid, false, "bad/id", valid),
                () -> queue.moveInQueue(valid, false, "bad/id", valid, new PositionInput(0)),
                () -> queue.skipPlaying(valid, false, "bad/id", new SkipInput(valid)),
                () -> queue.setStudioDelay(valid, false, "bad/id", new DelayInput(0)),
                () -> queue.setStudioQueuePolicy(valid, false, "bad/id", new QueuePolicyInput("ANYONE")),
                () -> playlist.getStudioPlaylist(valid, false, "bad/id"),
                () -> playlist.addToStudioPlaylist(valid, false, "bad/id", upload),
                () -> playlist.resolveStudioPlaylistSoundCloud(valid, false, "bad/id", "url"),
                () -> playlist.removeFromStudioPlaylist(valid, false, "bad/id", valid),
                () -> playlist.moveInStudioPlaylist(valid, false, "bad/id", valid, new PositionInput(0)));
        studios.forEach(op -> error(op, 404, "PLY-010"));
        java.util.List<Runnable> items = java.util.List.of(
                () -> queue.removeFromQueue(valid, false, "public-1", "bad"),
                () -> queue.moveInQueue(valid, false, "public-1", "bad", new PositionInput(0)),
                () -> queue.skipPlaying(valid, false, "public-1", new SkipInput("bad")),
                () -> queue.getItemMedia(valid, false, "bad"),
                () -> playlist.removeFromStudioPlaylist(valid, false, "public-1", "bad"),
                () -> playlist.moveInStudioPlaylist(valid, false, "public-1", "bad", new PositionInput(0)),
                () -> hall.removeFromHallPlaylist(valid, false, "bad"),
                () -> hall.moveInHallPlaylist(valid, false, "bad", new PositionInput(0)));
        items.forEach(op -> error(op, 404, "PLY-007"));
        var badUpload = new QueueAddInput("UPLOAD", null, null, "bad", false);
        error(() -> queue.addToQueue(valid, false, "public-1", badUpload), 404, "PLY-013");
        error(() -> playlist.addToStudioPlaylist(valid, false, "public-1", badUpload), 404, "PLY-013");
        error(() -> hall.addToHallPlaylist(valid, true, new HallAddInput(null, "bad", null, null)), 404, "PLY-013");
    }

    @Test
    void unknownEnumsFailBeforeIdsOrCallerLookup() {
        var caller = mock(PlaybackCaller.class);
        var queue = new PlaybackRequestService(
                caller,
                mock(QueueService.class),
                mock(PlaybackMediaService.class),
                mock(SoundCloudResolveService.class));
        var playlist = new StudioPlaylistRequests(caller, mock(StudioPlaylistService.class));
        var hall =
                new HallPlaylistRequests(caller, mock(HallPlaylistService.class), mock(SoundCloudResolveService.class));
        var input = new QueueAddInput("SPOTIFY", null, null, null, null);
        error(() -> queue.addToQueue("bad", false, "bad/id", input), 400, "COM-400");
        error(() -> playlist.addToStudioPlaylist("bad", false, "bad/id", input), 400, "COM-400");
        error(
                () -> hall.addToHallPlaylist("bad", false, new HallAddInput("SPOTIFY", null, null, null)),
                400,
                "COM-400");
        error(
                () -> queue.setStudioQueuePolicy("bad", false, "bad/id", new QueuePolicyInput("unknown")),
                400,
                "COM-400");
        verifyNoInteractions(caller);
    }

    @Test
    void enumFactoriesPreserveNamesWhitespaceAndOrdinals() {
        assertThat(ItemSource.of(" UPLOAD ")).isEqualTo(ItemSource.UPLOAD);
        assertThat(ItemSource.of("0")).isEqualTo(ItemSource.UPLOAD);
        assertThat(QueuePolicy.of("1")).isEqualTo(QueuePolicy.OWNER_AND_REGULARS);
        error(() -> ItemSource.of("99"), 400, "COM-400");
        error(() -> QueuePolicy.of("anyone"), 400, "COM-400");
    }
}
