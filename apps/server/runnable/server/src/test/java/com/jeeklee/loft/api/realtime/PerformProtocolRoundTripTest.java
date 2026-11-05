package com.jeeklee.loft.api.realtime;

import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.protocol.v1.ClientMessage;
import com.jeeklee.loft.protocol.v1.PerformMarginReport;
import com.jeeklee.loft.protocol.v1.PerformState;
import com.jeeklee.loft.protocol.v1.Scope;
import com.jeeklee.loft.protocol.v1.ServerMessage;
import com.jeeklee.loft.protocol.v1.SetTalkbackEnabled;
import com.jeeklee.loft.protocol.v1.TalkbackHold;
import org.junit.jupiter.api.Test;

class PerformProtocolRoundTripTest {
    @Test
    void stageMoveKeepsSignedCoordinatesFacingAndTag() throws Exception {
        var message = ServerMessage.newBuilder()
                .setStageMove(com.jeeklee.loft.protocol.v1.StageMove.newBuilder()
                        .setX(-240)
                        .setY(144)
                        .setFacing(com.jeeklee.loft.protocol.v1.Facing.FACING_LEFT))
                .build();
        assertThat(ServerMessage.parseFrom(message.toByteArray())).isEqualTo(message);
        assertThat(message.getSeq()).isZero();
        assertThat(message.getBodyCase().getNumber()).isEqualTo(121);
    }

    @Test
    void clientMessagesKeepTheirFieldsAndReservedNumbers() throws Exception {
        for (boolean value : new boolean[] {true, false}) {
            assertClient(
                    ClientMessage.newBuilder()
                            .setTalkbackHold(TalkbackHold.newBuilder().setHolding(value))
                            .build(),
                    120);
            assertClient(
                    ClientMessage.newBuilder()
                            .setSetTalkbackEnabled(
                                    SetTalkbackEnabled.newBuilder().setEnabled(value))
                            .build(),
                    121);
        }
        assertClient(
                ClientMessage.newBuilder()
                        .setPerformMarginReport(PerformMarginReport.newBuilder()
                                .setItemId("item")
                                .setChunks(-1)
                                .setLateChunks(2)
                                .setMinMarginMs(-120)
                                .setP01MarginMs(-30))
                        .build(),
                122);
    }

    @Test
    void fullAndEmptyStageKeepRoomScopeAndVersion() throws Exception {
        PerformState active = PerformState.newBuilder()
                .setStudioId("studio")
                .setVersion(1793836800000001L)
                .setItemId("item")
                .setPerformerUserId("u1")
                .setTalkbackEnabled(true)
                .addTalkbackUserIds("u2")
                .addTalkbackUserIds("u3")
                .setPerformerConnected(true)
                .build();
        PerformState empty = PerformState.newBuilder()
                .setStudioId("studio")
                .setVersion(1793836800000002L)
                .build();
        for (PerformState state : new PerformState[] {active, empty}) {
            ServerMessage message = ServerMessage.newBuilder()
                    .setScope(Scope.newBuilder().setWorldId("loft").setStudioId("studio"))
                    .setPerformState(state)
                    .build();
            assertThat(ServerMessage.parseFrom(message.toByteArray())).isEqualTo(message);
            assertThat(message.getSeq()).isZero();
            assertThat(message.getBodyCase().getNumber()).isEqualTo(120);
        }
    }

    private static void assertClient(ClientMessage message, int number) throws Exception {
        assertThat(ClientMessage.parseFrom(message.toByteArray())).isEqualTo(message);
        assertThat(message.getBodyCase().getNumber()).isEqualTo(number);
    }
}
