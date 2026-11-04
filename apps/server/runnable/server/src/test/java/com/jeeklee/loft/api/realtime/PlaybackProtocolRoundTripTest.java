package com.jeeklee.loft.api.realtime;

import static org.assertj.core.api.Assertions.assertThat;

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
import java.util.ArrayList;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/** M5 playback messages (P1): PlaybackState / RequestPlayback survive a round trip, and the wire bytes match TS. */
class PlaybackProtocolRoundTripTest {

    /** Same bytes as packages/protocol/test/playback.test.ts (field-by-field breakdown there). */
    private static final String PLAYBACK_STATE_GOLDEN = "120a" + "0a046c6f6674" + "12027331"
            + "d20552"
            + "0a09" + "73747564696f3a7331" + "1007"
            + "1a24" + "0a1c" + "0a026931" + "1002" + "1a027531" + "220174" + "28e807" + "3a0161" + "420162" + "4801"
            + "5003" + "5801"
            + "10d209" + "18f403"
            + "221a" + "0a026932" + "1001" + "1a027631" + "220179" + "28d00f" + "32027468" + "3a0161" + "420162"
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
                                .setSource(PlaybackSource.PLAYBACK_SOURCE_YOUTUBE)
                                .setSourceRef("v1")
                                .setTitle("y")
                                .setDurationMs(2000)
                                .setThumbnailUrl("th")
                                .setAddedByUserId("a")
                                .setAddedByName("b"))
                        .setListenerDelayMs(450))
                .build();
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

    /** Ruling R9: media URLs are never broadcast; the only URL is the public YouTube thumbnail. */
    @Test
    void playbackStateCarriesNoMediaUrl() {
        List<String> urlFields = new ArrayList<>();
        collectUrlFields(PlaybackState.getDescriptor(), new HashSet<>(), urlFields);

        assertThat(urlFields).containsExactly("loft.v1.PlaybackItem.thumbnail_url");
    }

    private static final Pattern URL_LIKE = Pattern.compile("url|uri|link|href");

    private static void collectUrlFields(Descriptor descriptor, Set<String> seen, List<String> out) {
        if (!seen.add(descriptor.getFullName())) {
            return;
        }
        for (FieldDescriptor field : descriptor.getFields()) {
            if (URL_LIKE.matcher(field.getName().toLowerCase(Locale.ROOT)).find()) {
                out.add(field.getFullName());
            }
            if (field.getType() == FieldDescriptor.Type.MESSAGE) {
                collectUrlFields(field.getMessageType(), seen, out);
            }
        }
    }
}
