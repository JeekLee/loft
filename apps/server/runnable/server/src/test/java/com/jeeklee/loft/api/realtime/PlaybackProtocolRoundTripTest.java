package com.jeeklee.loft.api.realtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.entry;

import com.google.protobuf.Descriptors.Descriptor;
import com.google.protobuf.Descriptors.FieldDescriptor;
import com.jeeklee.loft.protocol.v1.ClientMessage;
import com.jeeklee.loft.protocol.v1.LyricsKind;
import com.jeeklee.loft.protocol.v1.NowPlaying;
import com.jeeklee.loft.protocol.v1.PlaybackItem;
import com.jeeklee.loft.protocol.v1.PlaybackSource;
import com.jeeklee.loft.protocol.v1.PlaybackState;
import com.jeeklee.loft.protocol.v1.RequestPlayback;
import com.jeeklee.loft.protocol.v1.Scope;
import com.jeeklee.loft.protocol.v1.ServerMessage;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** M5 playback messages (P1): PlaybackState / RequestPlayback survive a round trip, and the wire bytes match TS. */
class PlaybackProtocolRoundTripTest {

    /** Same bytes as packages/protocol/test/playback.test.ts (field-by-field breakdown there). */
    private static final String PLAYBACK_STATE_GOLDEN = "120a" + "0a046c6f6674" + "12027331"
            + "d20554"
            + "0a09" + "73747564696f3a7331" + "1007"
            + "1a24" + "0a1c" + "0a026931" + "1002" + "1a027531" + "220174" + "28e807" + "3a0161" + "420162" + "4801"
            + "5003" + "5801"
            + "10d209" + "18f403"
            + "221c" + "0a026932" + "1003" + "1a027631" + "220179" + "28d00f" + "32027468" + "3a0161" + "420162"
            + "5001"
            + "28c203";

    private static ServerMessage playing() {
        return ServerMessage.newBuilder()
                .setSeq(0)
                .setScope(Scope.newBuilder().setWorldId("loft").setStudioId("s1"))
                .setPlaybackState(PlaybackState.newBuilder()
                        .setChannelId("studio:s1")
                        .setVersion(7)
                        .setNowPlaying(NowPlaying.newBuilder()
                                .setItem(PlaybackItem.newBuilder()
                                        .setItemId("i1")
                                        .setSource(PlaybackSource.PLAYBACK_SOURCE_UPLOAD)
                                        .setSourceRef("u1")
                                        .setTitle("t")
                                        .setDurationMs(1000)
                                        .setAddedByUserId("a")
                                        .setAddedByName("b")
                                        .setPerform(true)
                                        .setLyrics(LyricsKind.LYRICS_KIND_LRC)
                                        .setHasCover(true))
                                .setStartedAtServerMs(1234)
                                .setDelayMs(500))
                        .addUpcoming(PlaybackItem.newBuilder()
                                .setItemId("i2")
                                .setSource(PlaybackSource.PLAYBACK_SOURCE_SOUNDCLOUD)
                                .setSourceRef("v1")
                                .setTitle("y")
                                .setDurationMs(2000)
                                .setThumbnailUrl("th")
                                .setAddedByUserId("a")
                                .setAddedByName("b")
                                .setLyrics(LyricsKind.LYRICS_KIND_NONE))
                        .setListenerDelayMs(450))
                .build();
    }

    @Test
    void soundCloudSurvivesBinaryRoundTrip() throws Exception {
        PlaybackItem item = PlaybackItem.newBuilder()
                .setSource(PlaybackSource.PLAYBACK_SOURCE_SOUNDCLOUD)
                .setSourceRef("12345")
                .setSourceUrl("https://soundcloud.com/artist/track")
                .setThumbnailUrl("https://i1.sndcdn.com/art.jpg")
                .build();
        assertThat(PlaybackItem.parseFrom(item.toByteArray())).isEqualTo(item);
        assertThat(item.getSourceValue()).isEqualTo(3);
    }

    @Test
    void playbackStateSurvivesBinaryRoundTrip() throws Exception {
        ServerMessage message = playing();

        ServerMessage decoded = ServerMessage.parseFrom(message.toByteArray());

        assertThat(decoded).isEqualTo(message);
        assertThat(decoded.getBodyCase()).isEqualTo(ServerMessage.BodyCase.PLAYBACK_STATE);
    }

    @Test
    void idleChannelDecodesWithoutNowPlaying() throws Exception {
        PlaybackState idle = PlaybackState.newBuilder()
                .setChannelId("hall")
                .setVersion(1)
                .setListenerDelayMs(500)
                .build();

        PlaybackState decoded = PlaybackState.parseFrom(idle.toByteArray());

        assertThat(decoded.hasNowPlaying()).isFalse();
        assertThat(decoded.getUpcomingList()).isEmpty();
        assertThat(decoded.getVersion()).isEqualTo(1);
    }

    @Test
    void requestPlaybackIsOneofField90() throws Exception {
        ClientMessage message = ClientMessage.newBuilder()
                .setRequestPlayback(RequestPlayback.getDefaultInstance())
                .build();

        assertThat(HexFormat.of().formatHex(message.toByteArray())).isEqualTo("d20500");
        assertThat(ClientMessage.parseFrom(message.toByteArray()).getBodyCase())
                .isEqualTo(ClientMessage.BodyCase.REQUEST_PLAYBACK);
    }

    @Test
    void playbackStateMatchesTheGoldenBytesSharedWithTs() throws Exception {
        ServerMessage message = playing();

        assertThat(HexFormat.of().formatHex(message.toByteArray())).isEqualTo(PLAYBACK_STATE_GOLDEN);
        assertThat(ServerMessage.parseFrom(HexFormat.of().parseHex(PLAYBACK_STATE_GOLDEN)))
                .isEqualTo(message);
    }

    /** The EMPTY state (Ruling R19): nothing plays here; same bytes as the TS test. */
    @Test
    void emptyPlaybackStateIsJustTheOneofTag() throws Exception {
        ServerMessage empty = ServerMessages.emptyPlayback();

        assertThat(HexFormat.of().formatHex(empty.toByteArray())).isEqualTo("d20500");
        assertThat(empty.getSeq()).isZero();
        assertThat(empty.hasScope()).isFalse();
        assertThat(empty.getPlaybackState()).isEqualTo(PlaybackState.getDefaultInstance());
    }

    /**
     * Ruling R9: media URLs are never broadcast. Every field under PlaybackState is on this allow-list; a new one
     * must be added here on purpose (and must not be a media locator). URLs are public thumbnails and credit permalinks.
     */
    @Test
    void playbackStateFieldsAreOnTheAllowList() {
        Map<String, List<String>> fields = new LinkedHashMap<>();
        collectFields(PlaybackState.getDescriptor(), fields);

        assertThat(fields)
                .containsOnly(
                        entry(
                                "loft.v1.PlaybackState",
                                List.of(
                                        "channel_id",
                                        "version",
                                        "now_playing",
                                        "upcoming",
                                        "listener_delay_ms",
                                        "queue_policy")),
                        entry("loft.v1.NowPlaying", List.of("item", "started_at_server_ms", "delay_ms")),
                        entry(
                                "loft.v1.PlaybackItem",
                                List.of(
                                        "item_id",
                                        "source",
                                        "source_ref",
                                        "title",
                                        "duration_ms",
                                        "thumbnail_url",
                                        "added_by_user_id",
                                        "added_by_name",
                                        "perform",
                                        "lyrics",
                                        "has_cover",
                                        "source_url")));
    }

    private static void collectFields(Descriptor descriptor, Map<String, List<String>> out) {
        if (out.containsKey(descriptor.getFullName())) {
            return;
        }
        out.put(
                descriptor.getFullName(),
                descriptor.getFields().stream().map(FieldDescriptor::getName).toList());
        for (FieldDescriptor field : descriptor.getFields()) {
            if (field.getType() == FieldDescriptor.Type.MESSAGE) {
                collectFields(field.getMessageType(), out);
            }
        }
    }
}
