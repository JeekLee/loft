package dev.jeeklee.loft.api.realtime;

import static org.assertj.core.api.Assertions.assertThat;

import dev.jeeklee.loft.protocol.v1.ClientMessage;
import dev.jeeklee.loft.protocol.v1.Ping;
import dev.jeeklee.loft.protocol.v1.Pong;
import dev.jeeklee.loft.protocol.v1.Scope;
import dev.jeeklee.loft.protocol.v1.ServerMessage;
import java.util.HexFormat;
import org.junit.jupiter.api.Test;

class ProtocolRoundTripTest {

    @Test
    void serverMessagePongSurvivesBinaryRoundTrip() throws Exception {
        ServerMessage original = ServerMessage.newBuilder()
                .setSeq(0)
                .setPong(Pong.newBuilder().setClientSentAtMs(100).setServerNowMs(150))
                .build();

        ServerMessage decoded = ServerMessage.parseFrom(original.toByteArray());

        assertThat(decoded).isEqualTo(original);
        assertThat(decoded.getBodyCase()).isEqualTo(ServerMessage.BodyCase.PONG);
        assertThat(decoded.getPong().getServerNowMs()).isEqualTo(150L);
    }

    @Test
    void broadcastSeqAndScopeSurviveBinaryRoundTrip() throws Exception {
        ServerMessage original = ServerMessage.newBuilder()
                .setSeq(42)
                .setScope(Scope.newBuilder().setWorldId("w-1").setStudioId("s-1"))
                .setError(dev.jeeklee.loft.protocol.v1.Error.newBuilder()
                        .setCode("COM-400")
                        .setMessage("bad frame"))
                .build();

        ServerMessage decoded = ServerMessage.parseFrom(original.toByteArray());

        assertThat(decoded).isEqualTo(original);
        assertThat(decoded.getSeq()).isEqualTo(42L);
        assertThat(decoded.getScope().getWorldId()).isEqualTo("w-1");
        assertThat(decoded.getBodyCase()).isEqualTo(ServerMessage.BodyCase.ERROR);
    }

    /**
     * Same message and bytes as packages/protocol/test/roundtrip.test.ts: both sides pin the wire
     * encoding, so a field-number drift between the Java and TS generated code fails a test.
     */
    @Test
    void broadcastShapeMatchesTheGoldenBytesSharedWithTs() throws Exception {
        String golden = "082a" + "1208" + "0a027731" + "12027331" + "5a0e" + "0a07434f4d2d343030" + "1203626164";
        ServerMessage message = ServerMessage.newBuilder()
                .setSeq(42)
                .setScope(Scope.newBuilder().setWorldId("w1").setStudioId("s1"))
                .setError(dev.jeeklee.loft.protocol.v1.Error.newBuilder()
                        .setCode("COM-400")
                        .setMessage("bad"))
                .build();

        assertThat(HexFormat.of().formatHex(message.toByteArray())).isEqualTo(golden);
        assertThat(ServerMessage.parseFrom(HexFormat.of().parseHex(golden))).isEqualTo(message);
    }

    @Test
    void clientMessagePingSurvivesBinaryRoundTrip() throws Exception {
        ClientMessage original = ClientMessage.newBuilder()
                .setPing(Ping.newBuilder().setClientSentAtMs(100))
                .build();

        ClientMessage decoded = ClientMessage.parseFrom(original.toByteArray());

        assertThat(decoded).isEqualTo(original);
        assertThat(decoded.getPing().getClientSentAtMs()).isEqualTo(100L);
    }
}
