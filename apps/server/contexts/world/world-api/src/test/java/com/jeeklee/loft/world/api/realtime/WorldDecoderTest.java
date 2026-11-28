package com.jeeklee.loft.world.api.realtime;

import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.protocol.v1.*;
import com.jeeklee.loft.protocol.v1.ClientMessage;
import com.jeeklee.loft.world.application.dto.WorldCommand;
import com.jeeklee.loft.world.application.port.*;
import com.jeeklee.loft.world.application.service.*;
import com.jeeklee.loft.world.domain.exception.WorldErrorCode;
import com.jeeklee.loft.world.domain.model.common.*;
import com.jeeklee.loft.world.domain.model.common.Facing;
import com.jeeklee.loft.world.domain.model.common.ParticipantId;
import com.jeeklee.loft.world.domain.model.floor.FloorId;
import com.jeeklee.loft.world.domain.model.presence.ConnectionId;
import org.junit.jupiter.api.Test;

class WorldDecoderTest {
    static final ParticipantId LUNA = new ParticipantId("0190f0f0-0000-7000-8000-000000000001");
    static final ConnectionId CONN = new ConnectionId("c1");

    @Test
    void decodesClientCommandsWithUnsignedInputSeqAndUnspecifiedFacing() {
        Decoded move = decode(
                ClientMessage.newBuilder()
                        .setMove(Move.newBuilder()
                                .setX(-1)
                                .setY(40)
                                .setMoving(true)
                                .setInputSeq((int) 4_000_000_000L))
                        .build(),
                LUNA,
                CONN);
        // FACING_UNSPECIFIED keeps the previous facing (null in the command)
        assertThat(move.command())
                .isEqualTo(new WorldCommand.Move(LUNA, CONN, new WorldPoint(-1, 40), null, true, 4_000_000_000L));

        assertThat(decode(
                                ClientMessage.newBuilder()
                                        .setMove(Move.newBuilder()
                                                .setFacing(com.jeeklee.loft.protocol.v1.Facing.FACING_LEFT))
                                        .build(),
                                LUNA,
                                CONN)
                        .command())
                .isEqualTo(new WorldCommand.Move(LUNA, CONN, new WorldPoint(0, 0), Facing.LEFT, false, 0));
        assertThat(decode(
                                ClientMessage.newBuilder()
                                        .setUseElevator(UseElevator.newBuilder().setFloorId("2"))
                                        .build(),
                                LUNA,
                                CONN)
                        .command())
                .isEqualTo(new WorldCommand.UseElevator(LUNA, CONN, new FloorId("2")));
        assertThat(decode(
                                ClientMessage.newBuilder()
                                        .setSit(Sit.newBuilder().setSeatId("52"))
                                        .build(),
                                LUNA,
                                CONN)
                        .command())
                .isEqualTo(new WorldCommand.Sit(LUNA, CONN, "52"));
    }

    @Test
    void anUnspecifiedEmoteOrAnEmptyFloorOrSeatIsAWorldError() {
        assertThat(decode(
                                ClientMessage.newBuilder()
                                        .setSendEmote(SendEmote.getDefaultInstance())
                                        .build(),
                                LUNA,
                                CONN)
                        .error())
                .isEqualTo(WorldErrorCode.INVALID_EMOTE);
        assertThat(decode(
                                ClientMessage.newBuilder()
                                        .setSendEmote(SendEmote.newBuilder().setKindValue(99))
                                        .build(),
                                LUNA,
                                CONN)
                        .error())
                .isEqualTo(WorldErrorCode.INVALID_EMOTE);
        assertThat(decode(
                                ClientMessage.newBuilder()
                                        .setUseElevator(UseElevator.getDefaultInstance())
                                        .build(),
                                LUNA,
                                CONN)
                        .error())
                .isEqualTo(WorldErrorCode.UNKNOWN_FLOOR);
        assertThat(decode(
                                ClientMessage.newBuilder()
                                        .setSit(Sit.getDefaultInstance())
                                        .build(),
                                LUNA,
                                CONN)
                        .error())
                .isEqualTo(WorldErrorCode.UNKNOWN_SEAT);
    }

    @Test
    void leaveStudioDecodesToTheLeaveCommand() {
        Decoded leave = decode(
                ClientMessage.newBuilder()
                        .setLeaveStudio(com.jeeklee.loft.protocol.v1.LeaveStudio.getDefaultInstance())
                        .build(),
                LUNA,
                CONN);

        assertThat(leave.command()).isEqualTo(new WorldCommand.LeaveStudio(LUNA, CONN));
    }

    record Decoded(
            @org.jspecify.annotations.Nullable WorldCommand command,
            @org.jspecify.annotations.Nullable WorldErrorCode error) {}

    static Decoded decode(ClientMessage message, ParticipantId user, ConnectionId connection) {
        var command = new java.util.concurrent.atomic.AtomicReference<WorldCommand>();
        var error = new java.util.concurrent.atomic.AtomicReference<WorldErrorCode>();
        var execution = org.mockito.Mockito.mock(WorldExecution.class);
        org.mockito.Mockito.doAnswer(call -> {
                    command.set(call.getArgument(0));
                    return true;
                })
                .when(execution)
                .offer(org.mockito.ArgumentMatchers.any());
        var delivery = org.mockito.Mockito.mock(WorldClientDelivery.class);
        org.mockito.Mockito.doAnswer(call -> {
                    error.set(call.getArgument(1));
                    return null;
                })
                .when(delivery)
                .error(org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.any());
        new WorldClientService(new WorldFacade(execution), delivery)
                .submit(
                        connection.value(),
                        com.jeeklee.loft.world.api.realtime.WorldDecoder.decode(
                                message, user.value(), connection.value()));
        return new Decoded(command.get(), error.get());
    }
}
