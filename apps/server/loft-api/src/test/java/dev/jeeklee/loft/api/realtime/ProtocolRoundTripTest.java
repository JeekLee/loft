package dev.jeeklee.loft.api.realtime;

import static org.assertj.core.api.Assertions.assertThat;

import dev.jeeklee.loft.protocol.v1.ClientMessage;
import dev.jeeklee.loft.protocol.v1.Ping;
import dev.jeeklee.loft.protocol.v1.Pong;
import dev.jeeklee.loft.protocol.v1.Scope;
import dev.jeeklee.loft.protocol.v1.ServerMessage;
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
