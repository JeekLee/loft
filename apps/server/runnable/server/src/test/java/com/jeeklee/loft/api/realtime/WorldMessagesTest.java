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
import com.jeeklee.loft.world.application.port.RoomId;
import com.jeeklee.loft.world.domain.event.FloorEvent;
import com.jeeklee.loft.world.domain.event.WorldReply;
import com.jeeklee.loft.world.domain.exception.StudioEntryError;
import com.jeeklee.loft.world.domain.exception.WorldErrorCode;
import com.jeeklee.loft.world.domain.model.common.Facing;
import com.jeeklee.loft.world.domain.model.common.ParticipantId;
import com.jeeklee.loft.world.domain.model.common.WorldPoint;
import com.jeeklee.loft.world.domain.model.floor.FloorId;
import com.jeeklee.loft.world.domain.model.floor.FloorInfo;
import com.jeeklee.loft.world.domain.model.floor.FloorSnapshot;
import com.jeeklee.loft.world.domain.model.floor.FloorSummary;
import com.jeeklee.loft.world.domain.model.presence.Appearance;
import com.jeeklee.loft.world.domain.model.presence.ChatText;
import com.jeeklee.loft.world.domain.model.presence.ConnectionId;
import com.jeeklee.loft.world.domain.model.presence.EmoteKind;
import com.jeeklee.loft.world.domain.model.presence.LeaveReason;
import com.jeeklee.loft.world.domain.model.presence.PositionUpdate;
import com.jeeklee.loft.world.domain.model.presence.Presence;
import com.jeeklee.loft.world.domain.model.presence.Profile;
import com.jeeklee.loft.world.domain.model.studio.StudioExitReason;
import com.jeeklee.loft.world.domain.model.studio.StudioInfo;
import com.jeeklee.loft.world.domain.model.studio.StudioKind;
import com.jeeklee.loft.world.domain.model.studio.StudioSlot;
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
    void neonWireRoundTripsFloorSequenceAndSnapshotFieldSeven() throws Exception {
        var neon = new com.jeeklee.loft.world.domain.model.studio.StudioNeon(
                "public-1", com.jeeklee.loft.world.domain.model.studio.NeonSign.LISTEN);
        var update = messages.broadcast(
                new FloorBroadcast(new FloorId("1"), 7, new FloorEvent.StudioNeonChanged(neon), List.of(CONN)));
        var decoded = ServerMessage.parseFrom(update.toByteArray());
        assertThat(decoded.getStudioNeonChanged().getNeon().getStudioId()).isEqualTo("public-1");
        assertThat(decoded.getStudioNeonChanged().getNeon().getSign())
                .isEqualTo(com.jeeklee.loft.protocol.v1.NeonSign.NEON_SIGN_LISTEN);
        assertThat(decoded.getSeq()).isEqualTo(7);
        assertThat(decoded.getScope().getFloorId()).isEqualTo("1");
        assertThat(ServerMessage.STUDIO_NEON_CHANGED_FIELD_NUMBER).isEqualTo(240);
        assertThat(com.jeeklee.loft.protocol.v1.Snapshot.NEONS_FIELD_NUMBER).isEqualTo(7);
        var baseline = messages.reply(new WorldReply.Snapshot(
                new FloorSnapshot(7, LUNA, HALL, List.of(SEATED), List.of(), null, List.of(neon))));
        assertThat(ServerMessage.parseFrom(baseline.toByteArray()).getSnapshot().getNeonsList())
                .containsExactly(decoded.getStudioNeonChanged().getNeon());
    }

    @Test
    void announcementRevisionSurvivesUpdateAndReconnectSnapshotWire() throws Exception {
        var studio = new StudioInfo(
                "s", "방", LUNA, false, new FloorId("2"), 1, StudioKind.ALLOCATED, "", "", 0, "default", 42);
        var update = messages.broadcast(new FloorBroadcast(
                new FloorId("2"),
                3,
                new FloorEvent.StudioUpdated(studio),
                List.of(CONN),
                java.util.Set.of(),
                new RoomId("s")));
        assertThat(ServerMessage.parseFrom(update.toByteArray())
                        .getStudioUpdated()
                        .getStudio()
                        .getAnnouncementsRevision())
                .isEqualTo(42);
        var snapshot = new FloorSnapshot(
                3, LUNA, new FloorInfo(new FloorId("2"), 2, "studio"), List.of(SEATED), List.of(), studio);
        var wire = messages.reply(new WorldReply.Snapshot(snapshot));
        assertThat(ServerMessage.parseFrom(wire.toByteArray())
                        .getSnapshot()
                        .getStudio()
                        .getAnnouncementsRevision())
                .isEqualTo(42);
    }

    @Test
    void redesign_is_direct_and_keeps_room_scope_and_snapshot_on_the_wire() throws Exception {
        var studio =
                new StudioInfo("s", "방", LUNA, false, new FloorId("2"), 1, StudioKind.ALLOCATED, "", "", 0, "live");
        var room = new FloorSnapshot(
                17,
                LUNA,
                new FloorInfo(new FloorId("2"), 2, "studio-live"),
                List.of(SEATED.standing()),
                List.of(),
                studio);
        var message = ServerMessage.parseFrom(
                messages.reply(new WorldReply.StudioRedesigned(room)).toByteArray());
        assertThat(message.getSeq()).isZero();
        assertThat(message.getScope().getStudioId()).isEqualTo("s");
        assertThat(message.getScope().getFloorId()).isEmpty();
        assertThat(message.getStudioRedesigned().getSnapshot())
                .isEqualTo(messages.reply(new WorldReply.Snapshot(room)).getSnapshot());
    }

    @Test
    void studioDesignSurvivesProtobufWireRoundTrip() throws Exception {
        StudioInfo studio =
                new StudioInfo("s", "방", LUNA, false, new FloorId("2"), 1, StudioKind.ALLOCATED, "", "", 0, "vinyl");
        ServerMessage message = messages.broadcast(new FloorBroadcast(
                new FloorId("2"),
                3,
                new FloorEvent.StudioUpdated(studio),
                List.of(CONN),
                java.util.Set.of(),
                new RoomId("s")));
        assertThat(ServerMessage.parseFrom(message.toByteArray())
                        .getStudioUpdated()
                        .getStudio()
                        .getDesign())
                .isEqualTo("vinyl");
    }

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
                new FloorBroadcast(floor, 0, new FloorEvent.ChatBubble(LUNA, new ChatText("안녕"), at), List.of()));
        assertThat(chat.getSeq()).as("R3: a bubble is not sequenced").isZero();
        assertThat(chat.getChatBubble().getText()).isEqualTo("안녕");
        assertThat(chat.getChatBubble().getSentAtMs()).isEqualTo(1_700_000_000_123L);

        assertThat(messages.broadcast(new FloorBroadcast(
                                floor, 0, new FloorEvent.EmoteShown(LUNA, EmoteKind.MUSIC), List.of()))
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

        ServerMessage list = messages.reply(new WorldReply.FloorList(
                List.of(new FloorSummary(
                        new FloorInfo(new FloorId("2"), 2, "floor-template"),
                        3,
                        List.of(StudioSlot.empty(1), StudioSlot.empty(2)))),
                List.of(new StudioSlot(
                        com.jeeklee.loft.world.domain.model.studio.StudioSlotState.OCCUPIED,
                        "공개 작업실 1",
                        1,
                        "public-1",
                        2))));
        assertThat(list.getScope().getFloorId()).isEmpty();
        assertThat(list.getSeq()).isZero();
        assertThat(list.getFloorList().getPublicStudios(0).getStudioId()).isEqualTo("public-1");
        assertThat(list.getFloorList().getPublicStudios(0).getOnline()).isEqualTo(2);
        assertThat(list.getFloorList().getPublicStudios(0).getState())
                .isEqualTo(StudioSlotState.STUDIO_SLOT_STATE_OCCUPIED);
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

    // --- studios (M4)

    static final StudioInfo S2 = new StudioInfo(
            "0190f0f0-0000-7000-8000-0000000000aa", "루나의 방", LUNA, true, new FloorId("2"), 2, StudioKind.ALLOCATED);

    @Test
    void roomBroadcastsCarryTheStudioScopeAndFloorBroadcastsTheFloorScope() {
        ServerMessage inRoom = messages.broadcast(new FloorBroadcast(
                new FloorId("2"),
                4,
                new FloorEvent.PresenceJoined(SEATED),
                List.of(CONN),
                java.util.Set.of(),
                new RoomId(S2.studioId())));
        assertThat(inRoom.getSeq()).isEqualTo(4);
        assertThat(inRoom.getScope().getWorldId()).isEqualTo("loft");
        assertThat(inRoom.getScope().getStudioId()).isEqualTo(S2.studioId());
        assertThat(inRoom.getScope().getFloorId()).isEmpty();

        ServerMessage slot = messages.broadcast(new FloorBroadcast(
                new FloorId("2"),
                5,
                new FloorEvent.SlotUpdated(new StudioSlot(
                        com.jeeklee.loft.world.domain.model.studio.StudioSlotState.LOCKED,
                        "루나의 방",
                        2,
                        S2.studioId(),
                        3)),
                List.of(CONN)));
        assertThat(slot.getScope().getFloorId()).isEqualTo("2");
        assertThat(slot.getScope().getStudioId()).isEmpty();
        assertThat(slot.getStudioSlotUpdated().getSlot().getState())
                .isEqualTo(StudioSlotState.STUDIO_SLOT_STATE_LOCKED);
        assertThat(slot.getStudioSlotUpdated().getSlot().getSlot()).isEqualTo(2);
        assertThat(slot.getStudioSlotUpdated().getSlot().getOnline()).isEqualTo(3);
        assertThat(slot.getStudioSlotUpdated().getSlot().getStudioId()).isEqualTo(S2.studioId());

        ServerMessage updated = messages.broadcast(new FloorBroadcast(
                new FloorId("2"),
                6,
                new FloorEvent.StudioUpdated(S2),
                List.of(CONN),
                java.util.Set.of(),
                new RoomId(S2.studioId())));
        assertThat(updated.getStudioUpdated().getStudio().getLocked()).isTrue();
        assertThat(updated.getStudioUpdated().getStudio().getOwnerUserId()).isEqualTo(LUNA.value());
        assertThat(updated.getStudioUpdated().getStudio().getKind())
                .isEqualTo(com.jeeklee.loft.protocol.v1.StudioKind.STUDIO_KIND_ALLOCATED);
    }

    @Test
    void studioRepliesAreDirectWithTheScopeOfWhereTheReceiverNowIs() {
        FloorSnapshot room = new FloorSnapshot(
                7, LUNA, new FloorInfo(new FloorId("2"), 2, "studio"), List.of(SEATED), List.of(), S2);
        ServerMessage entered = messages.reply(new WorldReply.StudioEntered(S2, room));
        assertThat(entered.getSeq()).isZero();
        assertThat(entered.getScope().getStudioId()).isEqualTo(S2.studioId());
        assertThat(entered.getScope().getFloorId()).isEmpty();
        assertThat(entered.getStudioEntered().getStudio().getName()).isEqualTo("루나의 방");
        assertThat(entered.getStudioEntered().getSnapshot().getSeq()).isEqualTo(7);
        assertThat(entered.getStudioEntered().getSnapshot().getFloor().getMapId())
                .isEqualTo("studio");
        assertThat(entered.getStudioEntered().getSnapshot().getStudio().getStudioId())
                .isEqualTo(S2.studioId());

        // A snapshot request inside a room is answered in the room's scope.
        assertThat(messages.reply(new WorldReply.Snapshot(room)).getScope().getStudioId())
                .isEqualTo(S2.studioId());

        FloorSnapshot floor = new FloorSnapshot(
                9,
                LUNA,
                new FloorInfo(new FloorId("2"), 2, "floor-template"),
                List.of(),
                List.of(
                        StudioSlot.empty(1),
                        new StudioSlot(
                                com.jeeklee.loft.world.domain.model.studio.StudioSlotState.OCCUPIED, "a", 2, "x", 0)),
                null);
        ServerMessage exited =
                messages.reply(new WorldReply.StudioExited(S2.studioId(), StudioExitReason.CLOSED, floor));
        assertThat(exited.getScope().getFloorId()).isEqualTo("2");
        assertThat(exited.getScope().getStudioId()).isEmpty();
        assertThat(exited.getStudioExited().getReason())
                .isEqualTo(com.jeeklee.loft.protocol.v1.StudioExitReason.STUDIO_EXIT_REASON_CLOSED);
        assertThat(exited.getStudioExited().getSnapshot().getSlotsList())
                .extracting(s -> s.getState())
                .containsExactly(StudioSlotState.STUDIO_SLOT_STATE_EMPTY, StudioSlotState.STUDIO_SLOT_STATE_OCCUPIED);
        assertThat(exited.getStudioExited().getSnapshot().hasStudio()).isFalse();

        ServerMessage hint = messages.reply(new WorldReply.FloorsChanged());
        assertThat(hint.getSeq()).isZero();
        assertThat(hint.hasFloorsChanged()).isTrue();
        assertThat(hint.getScope().getFloorId()).isEmpty();

        ServerMessage refused = messages.reply(new WorldReply.Rejected(StudioEntryError.STUDIO_FULL));
        assertThat(refused.getError().getCode()).isEqualTo("STU-001");
    }

    @Test
    void leaveStudioDecodesToTheLeaveCommand() {
        WorldMessages.Decoded leave = WorldMessages.decode(
                ClientMessage.newBuilder()
                        .setLeaveStudio(com.jeeklee.loft.protocol.v1.LeaveStudio.getDefaultInstance())
                        .build(),
                LUNA,
                CONN);

        assertThat(leave.command()).isEqualTo(new WorldCommand.LeaveStudio(LUNA, CONN));
    }
}
