package com.jeeklee.loft.api.realtime;

import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.protocol.v1.Scope;
import com.jeeklee.loft.protocol.v1.ServerMessage;
import com.jeeklee.loft.protocol.v1.VoiceAudibleSet;
import java.util.HexFormat;
import org.junit.jupiter.api.Test;

/** M3 voice messages (V1): VoiceAudibleSet survives a binary round trip, and the wire bytes match TS. */
class VoiceProtocolRoundTripTest {

    private static final Scope FLOOR_1 =
            Scope.newBuilder().setWorldId("loft").setFloorId("1").build();

    @Test
    void voiceAudibleSetSurvivesBinaryRoundTrip() throws Exception {
        ServerMessage message = ServerMessage.newBuilder()
                .setSeq(0)
                .setScope(FLOOR_1)
                .setVoiceAudibleSet(VoiceAudibleSet.newBuilder()
                        .setVersion(3)
                        .addAudibleParticipantIds("u2")
                        .addAudibleParticipantIds("u7")
                        .addAllowedListenerIds("u7")
                        .addSameRoomParticipantIds("u7")
                        .setFullGainRadiusPx(64)
                        .setEnterRadiusPx(160)
                        .setLeaveRadiusPx(192))
                .build();

        ServerMessage decoded = ServerMessage.parseFrom(message.toByteArray());

        assertThat(decoded).isEqualTo(message);
        assertThat(decoded.getBodyCase()).isEqualTo(ServerMessage.BodyCase.VOICE_AUDIBLE_SET);
    }

    @Test
    void emptyAudibleSetDecodesAsEmptyLists() throws Exception {
        VoiceAudibleSet set = VoiceAudibleSet.newBuilder()
                .setVersion(1)
                .setFullGainRadiusPx(64)
                .setEnterRadiusPx(160)
                .setLeaveRadiusPx(192)
                .build();

        VoiceAudibleSet decoded = VoiceAudibleSet.parseFrom(set.toByteArray());

        assertThat(decoded.getAudibleParticipantIdsList()).isEmpty();
        assertThat(decoded.getSameRoomParticipantIdsList()).isEmpty();
        assertThat(decoded.getAllowedListenerIdsList()).isEmpty();
        assertThat(decoded.getVersion()).isEqualTo(1);
    }

    /** Same message and bytes as packages/protocol/test/voice.test.ts. */
    @Test
    void voiceAudibleSetMatchesTheGoldenBytesSharedWithTs() throws Exception {
        String golden = "1209" + "0a046c6f6674" + "1a0131" + "c20216" + "0803" + "12027532" + "1a027532" + "2040"
                + "28a001" + "30c001" + "3a027532";
        ServerMessage message = ServerMessage.newBuilder()
                .setSeq(0)
                .setScope(FLOOR_1)
                .setVoiceAudibleSet(VoiceAudibleSet.newBuilder()
                        .setVersion(3)
                        .addAudibleParticipantIds("u2")
                        .addSameRoomParticipantIds("u2")
                        .addAllowedListenerIds("u2")
                        .setFullGainRadiusPx(64)
                        .setEnterRadiusPx(160)
                        .setLeaveRadiusPx(192))
                .build();

        assertThat(HexFormat.of().formatHex(message.toByteArray())).isEqualTo(golden);
        assertThat(ServerMessage.parseFrom(HexFormat.of().parseHex(golden))).isEqualTo(message);
    }
}
