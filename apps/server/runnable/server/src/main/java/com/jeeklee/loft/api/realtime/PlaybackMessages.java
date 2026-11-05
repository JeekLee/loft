package com.jeeklee.loft.api.realtime;

import com.jeeklee.loft.playback.application.service.ItemView;
import com.jeeklee.loft.playback.application.service.NowPlayingView;
import com.jeeklee.loft.playback.application.service.PlaybackStateView;
import com.jeeklee.loft.playback.domain.model.ChannelId;
import com.jeeklee.loft.protocol.v1.LyricsKind;
import com.jeeklee.loft.protocol.v1.NowPlaying;
import com.jeeklee.loft.protocol.v1.PlaybackItem;
import com.jeeklee.loft.protocol.v1.PlaybackSource;
import com.jeeklee.loft.protocol.v1.PlaybackState;
import com.jeeklee.loft.protocol.v1.Scope;
import com.jeeklee.loft.protocol.v1.ServerMessage;

/**
 * {@link PlaybackStateView} → {@code loft.v1.PlaybackState} (M5 P6): a direct message ({@code seq = 0}) scoped to the
 * channel's room ({@code world_id + studio_id}) or, for the hall, {@code world_id + floor_id} of the hall map ({@code
 * playback.proto}). Built once per state and shared by every recipient. No media URL exists in the view (Ruling R9).
 */
final class PlaybackMessages {

    private final String worldId;
    /** The hall's {@code Scope.floor_id}: the world's hall map id ({@code AudienceDirectory.hallFloor}). */
    private final String hallFloor;

    PlaybackMessages(String worldId, String hallFloor) {
        this.worldId = worldId;
        this.hallFloor = hallFloor;
    }

    ServerMessage state(PlaybackStateView view) {
        PlaybackState.Builder state = PlaybackState.newBuilder()
                .setChannelId(view.channelId().value())
                .setVersion(view.version())
                .setListenerDelayMs(view.listenerDelayMs());
        NowPlayingView playing = view.nowPlaying();
        if (playing != null) {
            state.setNowPlaying(NowPlaying.newBuilder()
                    .setItem(item(playing.item()))
                    .setStartedAtServerMs(playing.startedAtServerMs())
                    .setDelayMs(playing.delayMs()));
        }
        view.upcoming().forEach(item -> state.addUpcoming(item(item)));
        return ServerMessage.newBuilder()
                .setSeq(0)
                .setScope(scope(view.channelId()))
                .setPlaybackState(state)
                .build();
    }

    private Scope scope(ChannelId channel) {
        Scope.Builder scope = Scope.newBuilder().setWorldId(worldId);
        channel.studioId().ifPresentOrElse(scope::setStudioId, () -> scope.setFloorId(hallFloor));
        return scope.build();
    }

    private static PlaybackItem item(ItemView item) {
        PlaybackItem.Builder builder = PlaybackItem.newBuilder()
                .setItemId(item.id().value())
                .setSource(
                        switch (item.source()) {
                            case SOUNDCLOUD -> PlaybackSource.PLAYBACK_SOURCE_SOUNDCLOUD;
                            case YOUTUBE -> PlaybackSource.PLAYBACK_SOURCE_YOUTUBE;
                            case UPLOAD -> PlaybackSource.PLAYBACK_SOURCE_UPLOAD;
                        })
                .setSourceRef(item.sourceRef())
                .setTitle(item.title())
                .setDurationMs(item.durationMs())
                .setAddedByUserId(item.addedBy().value())
                .setAddedByName(item.addedByName())
                .setPerform(item.perform())
                .setLyrics(
                        switch (item.lyrics()) {
                            case NONE -> LyricsKind.LYRICS_KIND_NONE;
                            case TEXT -> LyricsKind.LYRICS_KIND_TEXT;
                            case LRC -> LyricsKind.LYRICS_KIND_LRC;
                        })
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
