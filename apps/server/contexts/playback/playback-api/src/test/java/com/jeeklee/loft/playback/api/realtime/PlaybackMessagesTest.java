package com.jeeklee.loft.playback.api.realtime;

import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.playback.application.dto.ItemView;
import com.jeeklee.loft.playback.application.dto.NowPlayingView;
import com.jeeklee.loft.playback.application.dto.PlaybackStateView;
import com.jeeklee.loft.playback.domain.model.channel.ChannelId;
import com.jeeklee.loft.playback.domain.model.channel.ItemId;
import com.jeeklee.loft.playback.domain.model.channel.ItemSource;
import com.jeeklee.loft.playback.domain.model.common.MemberId;
import com.jeeklee.loft.protocol.v1.PlaybackItem;
import com.jeeklee.loft.protocol.v1.PlaybackSource;
import com.jeeklee.loft.protocol.v1.PlaybackState;
import com.jeeklee.loft.protocol.v1.ServerMessage;
import java.util.List;
import org.junit.jupiter.api.Test;

/** M5 P6: {@code PlaybackStateView} → {@code loft.v1.PlaybackState} (direct, seq 0, the channel's scope). */
class PlaybackMessagesTest {

    private static final String LUNA = "0190a000-0000-7000-8000-0000000000aa";
    private static final String UPLOAD = "0190a000-0000-7000-8000-000000000001";

    private final PlaybackMessages messages = new PlaybackMessages("loft", "1");

    @Test
    void defaultPlaylistFieldsSurviveBinaryWireRoundTrip() throws Exception {
        ItemView song = new ItemView(
                new ItemId("0190a000-0000-7000-8000-00000000000a"),
                ItemSource.UPLOAD,
                UPLOAD,
                "song",
                1000,
                null,
                new MemberId(LUNA),
                "name",
                false,
                false);
        var view = new PlaybackStateView(
                ChannelId.studio("public-1"),
                7,
                new NowPlayingView(song, 1500, 500, true),
                List.of(),
                500,
                com.jeeklee.loft.playback.domain.model.channel.QueuePolicy.ANYONE,
                List.of(song),
                4,
                2);
        PlaybackState state = ServerMessage.parseFrom(
                        messages.state(com.jeeklee.loft.playback.application.dto.RealtimePlaybackState.of(view))
                                .toByteArray())
                .getPlaybackState();
        assertThat(state.getNowPlaying().getFromPlaylist()).isTrue();
        assertThat(state.getPlaylistNextList())
                .extracting(PlaybackItem::getItemId)
                .containsExactly(song.id().value());
        assertThat(state.getPlaylistSize()).isEqualTo(4);
        assertThat(state.getPlaylistIndex()).isEqualTo(2);
        assertThat(state.getUpcomingList()).isEmpty();
    }

    @Test
    void aStudioStateCarriesEveryFieldAndTheStudioScope() {
        ItemView song = new ItemView(
                new ItemId("0190a000-0000-7000-8000-00000000000a"),
                ItemSource.UPLOAD,
                UPLOAD,
                "노래",
                61_000,
                null,
                new MemberId(LUNA),
                "루나",
                true,
                true);
        ItemView video = new ItemView(
                new ItemId("0190a000-0000-7000-8000-00000000000b"),
                ItemSource.SOUNDCLOUD,
                "dQw4w9WgXcQ",
                "영상",
                200_000,
                "https://i1.sndcdn.com/cover.jpg",
                new MemberId(LUNA),
                "루나",
                false,
                false);
        PlaybackStateView view = new PlaybackStateView(
                ChannelId.studio("public-1"),
                1_762_000_000_000_007L,
                new NowPlayingView(song, 1_762_000_001_500L, 650),
                List.of(video),
                700);

        ServerMessage message =
                messages.state(com.jeeklee.loft.playback.application.dto.RealtimePlaybackState.of(view));

        assertThat(message.getSeq()).isZero();
        assertThat(message.getScope().getWorldId()).isEqualTo("loft");
        assertThat(message.getScope().getStudioId()).isEqualTo("public-1");
        assertThat(message.getScope().getFloorId()).isEmpty();
        PlaybackState state = message.getPlaybackState();
        assertThat(state.getChannelId()).isEqualTo("studio:public-1");
        assertThat(state.getVersion()).isEqualTo(1_762_000_000_000_007L);
        assertThat(state.getListenerDelayMs()).isEqualTo(700);
        assertThat(state.getNowPlaying().getStartedAtServerMs()).isEqualTo(1_762_000_001_500L);
        assertThat(state.getNowPlaying().getDelayMs()).isEqualTo(650);
        PlaybackItem playing = state.getNowPlaying().getItem();
        assertThat(playing.getItemId()).isEqualTo("0190a000-0000-7000-8000-00000000000a");
        assertThat(playing.getSource()).isEqualTo(PlaybackSource.PLAYBACK_SOURCE_UPLOAD);
        assertThat(playing.getSourceRef()).isEqualTo(UPLOAD);
        assertThat(playing.getTitle()).isEqualTo("노래");
        assertThat(playing.getDurationMs()).isEqualTo(61_000);
        assertThat(playing.getThumbnailUrl()).isEmpty();
        assertThat(playing.getAddedByUserId()).isEqualTo(LUNA);
        assertThat(playing.getAddedByName()).isEqualTo("루나");
        assertThat(playing.getPerform()).isTrue();
        assertThat(playing.getHasCover()).isTrue();
        assertThat(state.getUpcomingList()).hasSize(1);
        PlaybackItem next = state.getUpcoming(0);
        assertThat(next.getSource()).isEqualTo(PlaybackSource.PLAYBACK_SOURCE_SOUNDCLOUD);
        assertThat(next.getThumbnailUrl()).isEqualTo("https://i1.sndcdn.com/cover.jpg");
    }

    @Test
    void broadcastsBothQueuePolicies() throws Exception {
        for (var policy : com.jeeklee.loft.playback.domain.model.channel.QueuePolicy.values()) {
            var view = new PlaybackStateView(ChannelId.studio("allocated"), 3, null, List.of(), 500, policy);
            var wire = ServerMessage.parseFrom(
                    messages.state(com.jeeklee.loft.playback.application.dto.RealtimePlaybackState.of(view))
                            .toByteArray());
            assertThat(wire.getPlaybackState().getQueuePolicy()).isEqualTo(policy.name());
        }
    }

    @Test
    void mapsSoundCloudAndItsCreditLink() throws Exception {
        ItemView track = new ItemView(
                new ItemId("0190a000-0000-7000-8000-00000000000c"),
                ItemSource.SOUNDCLOUD,
                "12345",
                "Artist - Track",
                10000,
                "https://i1.sndcdn.com/art.jpg",
                new MemberId(LUNA),
                "루나",
                false,
                false,
                "https://soundcloud.com/artist/track");
        ServerMessage encoded = messages.state(com.jeeklee.loft.playback.application.dto.RealtimePlaybackState.of(
                new PlaybackStateView(ChannelId.HALL, 1, null, List.of(track), 500)));
        PlaybackItem item = ServerMessage.parseFrom(encoded.toByteArray())
                .getPlaybackState()
                .getUpcoming(0);
        assertThat(item.getSource()).isEqualTo(PlaybackSource.PLAYBACK_SOURCE_SOUNDCLOUD);
        assertThat(item.getSourceRef()).isEqualTo("12345");
        assertThat(item.getSourceUrl()).isEqualTo(track.sourceUrl());
        assertThat(item.getThumbnailUrl()).isEqualTo(track.thumbnailUrl());
    }

    @Test
    void anIdleHallStateHasNoNowPlayingAndTheFloorOneScope() {
        ServerMessage message = messages.state(com.jeeklee.loft.playback.application.dto.RealtimePlaybackState.of(
                new PlaybackStateView(ChannelId.HALL, 5, null, List.of(), 500)));

        assertThat(message.getSeq()).isZero();
        assertThat(message.getScope().getFloorId()).isEqualTo("1");
        assertThat(message.getScope().getStudioId()).isEmpty();
        assertThat(message.getPlaybackState().hasNowPlaying()).isFalse();
        assertThat(message.getPlaybackState().getChannelId()).isEqualTo("hall");
        assertThat(message.getPlaybackState().getVersion()).isEqualTo(5);
    }
}
