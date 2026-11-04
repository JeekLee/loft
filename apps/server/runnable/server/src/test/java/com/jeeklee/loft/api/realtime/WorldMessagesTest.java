package com.jeeklee.loft.api.realtime;

import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.protocol.v1.ClientMessage;
import com.jeeklee.loft.protocol.v1.Move;
import com.jeeklee.loft.protocol.v1.PresenceLeftReason;
import com.jeeklee.loft.protocol.v1.SendEmote;
import com.jeeklee.loft.protocol.v1.ServerMessage;
import com.jeeklee.loft.protocol.v1.Sit;
import com.jeeklee.loft.protocol.v1.StudioSlotState;
import com.jeeklee.loft.protocol.v1.UseElevator;
import com.jeeklee.loft.world.application.command.WorldCommand;
import com.jeeklee.loft.world.application.port.FloorBroadcast;
import com.jeeklee.loft.world.domain.event.FloorEvent;
import com.jeeklee.loft.world.domain.event.WorldReply;
import com.jeeklee.loft.world.domain.exception.WorldErrorCode;
import com.jeeklee.loft.world.domain.model.Appearance;
import com.jeeklee.loft.world.domain.model.ChatText;
import com.jeeklee.loft.world.domain.model.ConnectionId;
import com.jeeklee.loft.world.domain.model.EmoteKind;
import com.jeeklee.loft.world.domain.model.Facing;
import com.jeeklee.loft.world.domain.model.FloorId;
import com.jeeklee.loft.world.domain.model.FloorInfo;
import com.jeeklee.loft.world.domain.model.FloorSnapshot;
import com.jeeklee.loft.world.domain.model.FloorSummary;
import com.jeeklee.loft.world.domain.model.LeaveReason;
import com.jeeklee.loft.world.domain.model.ParticipantId;
import com.jeeklee.loft.world.domain.model.PositionUpdate;
import com.jeeklee.loft.world.domain.model.Presence;
import com.jeeklee.loft.world.domain.model.Profile;
import com.jeeklee.loft.world.domain.model.StudioSlot;
import com.jeeklee.loft.world.domain.model.WorldPoint;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class WorldMessagesTest {

    static final ParticipantId LUNA = new ParticipantId("0190f0f0-0000-7000-8000-000000000001");
    static final ConnectionId CONN = new ConnectionId("c1");
    static final FloorInfo HALL = new FloorInfo(new FloorId("1"), 1, "hall-1f");
    static final Profile PROFILE = new Profile("루나", "0042", new Appearance("tone-2", "short", "brown", "tee", "none"));
    static final Presence SEATED = new Presence(LUNA, PROFILE, new WorldPoint(272, 137), Facing.UP, false, "52");

    private final WorldMessages messages = new WorldMessages("loft");

    @Test
    void aFloorBroadcastCarriesItsSeqAndTheWorldAndFloorScope() {
        ServerMessage message = messages.broadcast(new FloorBroadcast(
                new FloorId("2"), 7, new FloorEvent.PresenceLeft(LUNA, LeaveReason.FLOOR_CHANGED), List.of(CONN)));

        assertThat(message.getSeq()).isEqualTo(7);
        assertThat(message.getScope().getWorldId()).isEqualTo("loft");
        assertThat(message.getScope().getFloorId()).isEqualTo("2");
        assertThat(message.getPresenceLeft().getUserId()).isEqualTo(LUNA.value());
        assertThat(message.getPresenceLeft().getReason())
                .isEqualTo(PresenceLeftReason.PRESENCE_LEFT_REASON_FLOOR_CHANGED);
    }

    @Test
    void everyFloorEventMapsToItsBody() {
        FloorId floor = new FloorId("1");
        Instant at = Instant.ofEpochMilli(1_700_000_000_123L);
        ServerMessage joined =
                messages.broadcast(new FloorBroadcast(floor, 1, new FloorEvent.PresenceJoined(SEATED), List.of()));
        assertThat(joined.getPresenceJoined().getPresence().getDisplayName()).isEqualTo("루나");
        assertThat(joined.getPresenceJoined().getPresence().getTag()).isEqualTo("0042");
        assertThat(joined.getPresenceJoined().getPresence().getAppearance().getHairColor())
                .isEqualTo("brown");
        assertThat(joined.getPresenceJoined().getPresence().getX()).isEqualTo(272);
        assertThat(joined.getPresenceJoined().getPresence().getY()).isEqualTo(137);
        assertThat(joined.getPresenceJoined().getPresence().getFacing())
                .isEqualTo(com.jeeklee.loft.protocol.v1.Facing.FACING_UP);
        assertThat(joined.getPresenceJoined().getPresence().getSeatId()).isEqualTo("52");

        ServerMessage batch = messages.broadcast(new FloorBroadcast(
                floor,
                2,
                new FloorEvent.PositionsBatch(
                        List.of(new PositionUpdate(LUNA, new WorldPoint(-3, 9), Facing.LEFT, true))),
                List.of()));
        assertThat(batch.getPositionsBatch().getPositions(0).getX()).isEqualTo(-3);
        assertThat(batch.getPositionsBatch().getPositions(0).getMoving()).isTrue();

        ServerMessage chat = messages.broadcast(
                new FloorBroadcast(floor, 3, new FloorEvent.ChatBubble(LUNA, new ChatText("안녕"), at), List.of()));
        assertThat(chat.getChatBubble().getText()).isEqualTo("안녕");
        assertThat(chat.getChatBubble().getSentAtMs()).isEqualTo(1_700_000_000_123L);

        assertThat(messages.broadcast(new FloorBroadcast(
                                floor, 4, new FloorEvent.EmoteShown(LUNA, EmoteKind.MUSIC), List.of()))
                        .getEmote()
                        .getKind())
                .isEqualTo(com.jeeklee.loft.protocol.v1.EmoteKind.EMOTE_KIND_MUSIC);
        assertThat(messages.broadcast(new FloorBroadcast(floor, 5, new FloorEvent.SitState(LUNA, null), List.of()))
                        .getSitState()
                        .getSeatId())
                .isEmpty();
        assertThat(messages.broadcast(
                                new FloorBroadcast(floor, 6, new FloorEvent.PresenceUpdated(LUNA, PROFILE), List.of()))
                        .getPresenceUpdated()
                        .getAppearance()
                        .getOutfit())
                .isEqualTo("tee");
    }

    @Test
    void directRepliesHaveSeqZeroAndSnapshotsTheirFloorScope() {
        FloorSnapshot snapshot = new FloorSnapshot(12, LUNA, HALL, List.of(SEATED));

        ServerMessage reply = messages.reply(new WorldReply.Snapshot(snapshot));
        assertThat(reply.getSeq()).isZero();
        assertThat(reply.getScope().getFloorId()).isEqualTo("1");
        assertThat(reply.getSnapshot().getSeq()).isEqualTo(12);
        assertThat(reply.getSnapshot().getSelfUserId()).isEqualTo(LUNA.value());
        assertThat(reply.getSnapshot().getFloor().getMapId()).isEqualTo("hall-1f");
        assertThat(reply.getSnapshot().getPresencesCount()).isEqualTo(1);

        ServerMessage changed =
                messages.reply(new WorldReply.FloorChanged(new FloorId("2"), new FloorId("1"), snapshot));
        assertThat(changed.getSeq()).isZero();
        assertThat(changed.getScope().getFloorId()).isEqualTo("1");
        assertThat(changed.getFloorChanged().getFromFloorId()).isEqualTo("2");
        assertThat(changed.getFloorChanged().getSnapshot().getSeq()).isEqualTo(12);

        ServerMessage list = messages.reply(new WorldReply.FloorList(List.of(new FloorSummary(
                new FloorInfo(new FloorId("2"), 2, "floor-template"),
                3,
                List.of(StudioSlot.empty(), StudioSlot.empty())))));
        assertThat(list.getScope().getFloorId()).isEmpty();
        assertThat(list.getFloorList().getFloors(0).getOnline()).isEqualTo(3);
        assertThat(list.getFloorList().getFloors(0).getSlotsList())
                .extracting(s -> s.getState())
                .containsExactly(StudioSlotState.STUDIO_SLOT_STATE_EMPTY, StudioSlotState.STUDIO_SLOT_STATE_EMPTY);

        ServerMessage correction =
                messages.reply(new WorldReply.PositionCorrection(new WorldPoint(5, 6), Facing.RIGHT, 4_000_000_000L));
        assertThat(correction.getPositionCorrection().getLastInputSeq()).isEqualTo((int) 4_000_000_000L);

        ServerMessage error = messages.reply(new WorldReply.Rejected(WorldErrorCode.WORLD_FULL));
        assertThat(error.getSeq()).isZero();
        assertThat(error.getError().getCode()).isEqualTo("WLD-001");
    }

    @Test
    void decodesClientCommandsWithUnsignedInputSeqAndUnspecifiedFacing() {
        WorldMessages.Decoded move = WorldMessages.decode(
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

        assertThat(WorldMessages.decode(
                                ClientMessage.newBuilder()
                                        .setMove(Move.newBuilder()
                                                .setFacing(com.jeeklee.loft.protocol.v1.Facing.FACING_LEFT))
                                        .build(),
                                LUNA,
                                CONN)
                        .command())
                .isEqualTo(new WorldCommand.Move(LUNA, CONN, new WorldPoint(0, 0), Facing.LEFT, false, 0));
        assertThat(WorldMessages.decode(
                                ClientMessage.newBuilder()
                                        .setUseElevator(UseElevator.newBuilder().setFloorId("2"))
                                        .build(),
                                LUNA,
                                CONN)
                        .command())
                .isEqualTo(new WorldCommand.UseElevator(LUNA, CONN, new FloorId("2")));
        assertThat(WorldMessages.decode(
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
        assertThat(WorldMessages.decode(
                                ClientMessage.newBuilder()
                                        .setSendEmote(SendEmote.getDefaultInstance())
                                        .build(),
                                LUNA,
                                CONN)
                        .error())
                .isEqualTo(WorldErrorCode.INVALID_EMOTE);
        assertThat(WorldMessages.decode(
                                ClientMessage.newBuilder()
                                        .setSendEmote(SendEmote.newBuilder().setKindValue(99))
                                        .build(),
                                LUNA,
                                CONN)
                        .error())
                .isEqualTo(WorldErrorCode.INVALID_EMOTE);
        assertThat(WorldMessages.decode(
                                ClientMessage.newBuilder()
                                        .setUseElevator(UseElevator.getDefaultInstance())
                                        .build(),
                                LUNA,
                                CONN)
                        .error())
                .isEqualTo(WorldErrorCode.UNKNOWN_FLOOR);
        assertThat(WorldMessages.decode(
                                ClientMessage.newBuilder()
                                        .setSit(Sit.getDefaultInstance())
                                        .build(),
                                LUNA,
                                CONN)
                        .error())
                .isEqualTo(WorldErrorCode.UNKNOWN_SEAT);
    }
}
