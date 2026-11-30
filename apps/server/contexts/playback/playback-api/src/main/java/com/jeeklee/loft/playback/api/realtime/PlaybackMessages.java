package com.jeeklee.loft.playback.api.realtime;

import com.jeeklee.loft.playback.application.dto.RealtimePlaybackState;
import com.jeeklee.loft.playback.application.port.PlaybackEncoding;
import com.jeeklee.loft.protocol.v1.NowPlaying;
import com.jeeklee.loft.protocol.v1.PlaybackItem;
import com.jeeklee.loft.protocol.v1.PlaybackSource;
import com.jeeklee.loft.protocol.v1.PlaybackState;
import com.jeeklee.loft.protocol.v1.Scope;
import com.jeeklee.loft.protocol.v1.ServerMessage;
import lombok.RequiredArgsConstructor;

/**
 * {@link RealtimePlaybackState} → {@code loft.v1.PlaybackState} (M5 P6): a direct message ({@code seq = 0}) scoped to the
 * channel's room ({@code world_id + studio_id}) or, for the hall, {@code world_id + floor_id} of the hall map ({@code
 * playback.proto}). Built once per state and shared by every recipient. No media URL exists in the view (Ruling R9).
 */
@RequiredArgsConstructor
public final class PlaybackMessages implements PlaybackEncoding {
    @Override
    public byte[] encode(RealtimePlaybackState state) {
        return state(state).toByteArray();
    }

    @Override
    public byte[] emptyFrame() {
        return empty().toByteArray();
    }

    private final String worldId;
    /** The hall's {@code Scope.floor_id}: the world's hall map id ({@code AudienceDirectory.hallFloor}). */
    private final String hallFloor;

    public ServerMessage state(RealtimePlaybackState view) {
        PlaybackState.Builder state = PlaybackState.newBuilder()
                .setChannelId(view.channelId())
                .setVersion(view.version())
                .setListenerDelayMs(view.listenerDelayMs())
                .setQueuePolicy(view.queuePolicy())
                .setPlaylistSize(view.playlistSize())
                .setPlaylistIndex(view.playlistIndex());
        view.playlistNext().forEach(item -> state.addPlaylistNext(item(item)));
        RealtimePlaybackState.Playing playing = view.nowPlaying();
        if (playing != null) {
            state.setNowPlaying(NowPlaying.newBuilder()
                    .setItem(item(playing.item()))
                    .setStartedAtServerMs(playing.startedAtServerMs())
                    .setDelayMs(playing.delayMs())
                    .setFromPlaylist(playing.fromPlaylist()));
        }
        view.upcoming().forEach(item -> state.addUpcoming(item(item)));
        return ServerMessage.newBuilder()
                .setSeq(0)
                .setScope(scope(view.studioId()))
                .setPlaybackState(state)
                .build();
    }

    public static ServerMessage empty() {
        return ServerMessage.newBuilder()
                .setSeq(0)
                .setPlaybackState(PlaybackState.getDefaultInstance())
                .build();
    }

    private Scope scope(@org.jspecify.annotations.Nullable String studioId) {
        Scope.Builder scope = Scope.newBuilder().setWorldId(worldId);
        if (studioId == null) scope.setFloorId(hallFloor);
        else scope.setStudioId(studioId);
        return scope.build();
    }

    private static PlaybackItem item(RealtimePlaybackState.Item item) {
        PlaybackItem.Builder builder = PlaybackItem.newBuilder()
                .setItemId(item.id())
                .setSource(
                        switch (item.source()) {
                            case "SOUNDCLOUD" -> PlaybackSource.PLAYBACK_SOURCE_SOUNDCLOUD;
                            case "UPLOAD" -> PlaybackSource.PLAYBACK_SOURCE_UPLOAD;
                            default -> throw new IllegalArgumentException("Unknown playback source");
                        })
                .setSourceRef(item.sourceRef())
                .setTitle(item.title())
                .setDurationMs(item.durationMs())
                .setAddedByUserId(item.addedBy())
                .setAddedByName(item.addedByName())
                .setPerform(item.perform())
                .setHasCover(item.hasCover());
        String sourceUrl = item.sourceUrl();
        if (sourceUrl != null) builder.setSourceUrl(sourceUrl);
        String thumbnail = item.thumbnailUrl();
        if (thumbnail != null) {
            builder.setThumbnailUrl(thumbnail);
        }
        return builder.build();
    }
}
