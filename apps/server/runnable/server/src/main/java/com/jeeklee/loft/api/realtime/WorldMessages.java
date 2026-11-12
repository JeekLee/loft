package com.jeeklee.loft.api.realtime;

import com.jeeklee.loft.protocol.v1.AvatarAppearance;
import com.jeeklee.loft.protocol.v1.ChatBubble;
import com.jeeklee.loft.protocol.v1.ClientMessage;
import com.jeeklee.loft.protocol.v1.Emote;
import com.jeeklee.loft.protocol.v1.Error;
import com.jeeklee.loft.protocol.v1.FloorChanged;
import com.jeeklee.loft.protocol.v1.FloorList;
import com.jeeklee.loft.protocol.v1.FloorsChanged;
import com.jeeklee.loft.protocol.v1.PositionCorrection;
import com.jeeklee.loft.protocol.v1.PositionsBatch;
import com.jeeklee.loft.protocol.v1.PresenceJoined;
import com.jeeklee.loft.protocol.v1.PresenceLeft;
import com.jeeklee.loft.protocol.v1.PresenceLeftReason;
import com.jeeklee.loft.protocol.v1.PresenceUpdated;
import com.jeeklee.loft.protocol.v1.Scope;
import com.jeeklee.loft.protocol.v1.ServerMessage;
import com.jeeklee.loft.protocol.v1.SitState;
import com.jeeklee.loft.protocol.v1.Snapshot;
import com.jeeklee.loft.protocol.v1.StudioEntered;
import com.jeeklee.loft.protocol.v1.StudioExitReason;
import com.jeeklee.loft.protocol.v1.StudioExited;
import com.jeeklee.loft.protocol.v1.StudioKind;
import com.jeeklee.loft.protocol.v1.StudioNoticeKind;
import com.jeeklee.loft.protocol.v1.StudioSlotState;
import com.jeeklee.loft.protocol.v1.StudioSlotUpdated;
import com.jeeklee.loft.protocol.v1.StudioUpdated;
import com.jeeklee.loft.protocol.v1.VoiceAudibleSet;
import com.jeeklee.loft.shared.exception.ErrorCode;
import com.jeeklee.loft.world.application.command.WorldCommand;
import com.jeeklee.loft.world.application.port.AudibleSet;
import com.jeeklee.loft.world.application.port.FloorBroadcast;
import com.jeeklee.loft.world.application.port.RoomId;
import com.jeeklee.loft.world.application.port.StudioNotice;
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
import com.jeeklee.loft.world.domain.model.HearingRange;
import com.jeeklee.loft.world.domain.model.LeaveReason;
import com.jeeklee.loft.world.domain.model.ParticipantId;
import com.jeeklee.loft.world.domain.model.PositionUpdate;
import com.jeeklee.loft.world.domain.model.Presence;
import com.jeeklee.loft.world.domain.model.Profile;
import com.jeeklee.loft.world.domain.model.StudioInfo;
import com.jeeklee.loft.world.domain.model.StudioSlot;
import com.jeeklee.loft.world.domain.model.WorldPoint;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;

/**
 * Protobuf ↔ world mapping, the only place that knows both (CONTEXT_MAP: the world never sees generated types).
 *
 * <p>Outbound: a floor broadcast keeps its floor seq and carries {@code Scope{world_id, floor_id}}; a direct reply has
 * {@code seq = 0} (ADR-0004), a Snapshot/FloorChanged reply the scope of its (new) floor, every other reply the world
 * scope only. M4: a room broadcast (and a room snapshot, StudioEntered) carries {@code Scope{world_id, studio_id}};
 * StudioExited carries the scope of the floor returned to. Inbound: {@link #decode} turns a world command body into a {@link WorldCommand}; what the world model
 * cannot express ({@code EMOTE_KIND_UNSPECIFIED}, an empty floor or seat id) becomes a WLD error instead.
 */
public final class WorldMessages {

    private final String worldId;
    private final HearingRange hearing;

    /** With the default hearing range (Ruling R1). */
    public WorldMessages(String worldId) {
        this(worldId, HearingRange.defaults());
    }

    /** {@code hearing} is the actor's ({@code WorldSettings.hearing}): its radii go out with every audible set. */
    public WorldMessages(String worldId, HearingRange hearing) {
        this.worldId = worldId;
        this.hearing = hearing;
    }

    /**
     * M3 V5: a listener's {@code VoiceAudibleSet}, a direct message ({@code seq = 0}) with the listener's floor scope
     * (or room scope in a studio, like every room message), the full set, the same-room subset and the radii.
     */
    public ServerMessage audibleSet(AudibleSet set) {
        RoomId room = set.room();
        return ServerMessage.newBuilder()
                .setSeq(0)
                .setScope(room == null ? scope(set.floor()) : studioScope(room.studioId()))
                .setVoiceAudibleSet(VoiceAudibleSet.newBuilder()
                        .setVersion(set.version())
                        .addAllAudibleParticipantIds(ids(set.audible()))
                        .addAllAllowedListenerIds(ids(set.allowed()))
                        .addAllSameRoomParticipantIds(ids(set.sameRoom()))
                        .setFullGainRadiusPx(px(hearing.fullGainPx()))
                        .setEnterRadiusPx(px(hearing.enterPx()))
                        .setLeaveRadiusPx(px(hearing.leavePx())))
                .build();
    }

    public ServerMessage performState(com.jeeklee.loft.world.application.port.PerformState state) {
        return ServerMessage.newBuilder()
                .setSeq(0)
                .setScope(studioScope(state.studioId()))
                .setPerformState(com.jeeklee.loft.protocol.v1.PerformState.newBuilder()
                        .setStudioId(state.studioId())
                        .setVersion(state.version())
                        .setItemId(state.itemId())
                        .setPerformerUserId(state.performerUserId())
                        .setTalkbackEnabled(state.talkbackEnabled())
                        .addAllTalkbackUserIds(ids(state.talkbackUserIds()))
                        .setPerformerConnected(state.performerConnected()))
                .build();
    }

    /** Sorted, so equal sets encode to equal frames (tests and logs). */
    private static List<String> ids(Set<ParticipantId> participants) {
        return participants.stream().map(ParticipantId::value).sorted().collect(Collectors.toList());
    }

    private static int px(double radius) {
        return (int) Math.round(radius);
    }

    // --- outbound

    public ServerMessage broadcast(FloorBroadcast broadcast) {
        ServerMessage.Builder message =
                ServerMessage.newBuilder().setSeq(broadcast.seq()).setScope(broadcastScope(broadcast));
        switch (broadcast.event()) {
            case FloorEvent.PositionsBatch e -> {
                PositionsBatch.Builder batch = PositionsBatch.newBuilder();
                e.positions().forEach(p -> batch.addPositions(position(p)));
                message.setPositionsBatch(batch);
            }
            case FloorEvent.PresenceJoined e ->
                message.setPresenceJoined(PresenceJoined.newBuilder().setPresence(presence(e.presence())));
            case FloorEvent.PresenceLeft e ->
                message.setPresenceLeft(
                        PresenceLeft.newBuilder().setUserId(e.userId().value()).setReason(reason(e.reason())));
            case FloorEvent.PresenceUpdated e ->
                message.setPresenceUpdated(PresenceUpdated.newBuilder()
                        .setUserId(e.userId().value())
                        .setDisplayName(e.profile().displayName())
                        .setTag(e.profile().tag())
                        .setAppearance(appearance(e.profile().appearance()))
                        .setAway(e.away()));
            case FloorEvent.ChatBubble e ->
                message.setChatBubble(ChatBubble.newBuilder()
                        .setUserId(e.userId().value())
                        .setText(e.text().value())
                        .setSentAtMs(e.sentAt().toEpochMilli()));
            case FloorEvent.EmoteShown e ->
                message.setEmote(
                        Emote.newBuilder().setUserId(e.userId().value()).setKind(emote(e.kind())));
            case FloorEvent.SitState e ->
                message.setSitState(SitState.newBuilder()
                        .setUserId(e.userId().value())
                        .setSeatId(Objects.requireNonNullElse(e.seatId(), "")));
            case FloorEvent.SlotUpdated e ->
                message.setStudioSlotUpdated(StudioSlotUpdated.newBuilder().setSlot(slot(e.slot())));
            case FloorEvent.StudioUpdated e ->
                message.setStudioUpdated(StudioUpdated.newBuilder().setStudio(studioInfo(e.studio())));
        }
        return message.build();
    }

    public ServerMessage reply(WorldReply reply) {
        ServerMessage.Builder message = ServerMessage.newBuilder().setSeq(0);
        switch (reply) {
            case WorldReply.Snapshot r ->
                message.setScope(snapshotScope(r.snapshot())).setSnapshot(snapshot(r.snapshot()));
            case WorldReply.FloorChanged r ->
                message.setScope(scope(r.to()))
                        .setFloorChanged(FloorChanged.newBuilder()
                                .setFromFloorId(r.from().value())
                                .setToFloorId(r.to().value())
                                .setSnapshot(snapshot(r.snapshot())));
            case WorldReply.FloorList r -> {
                FloorList.Builder list = FloorList.newBuilder();
                r.floors().forEach(f -> list.addFloors(summary(f)));
                r.publicStudios().forEach(s -> list.addPublicStudios(slot(s)));
                message.setScope(worldScope()).setFloorList(list);
            }
            case WorldReply.StageMove r ->
                message.setScope(worldScope())
                        .setStageMove(com.jeeklee.loft.protocol.v1.StageMove.newBuilder()
                                .setX(r.position().x())
                                .setY(r.position().y())
                                .setFacing(facing(r.facing())));
            case WorldReply.PositionCorrection r ->
                message.setScope(worldScope())
                        .setPositionCorrection(PositionCorrection.newBuilder()
                                .setX(r.position().x())
                                .setY(r.position().y())
                                .setFacing(facing(r.facing()))
                                // uint32 on the wire: the low 32 bits of the echoed input seq.
                                .setLastInputSeq((int) r.lastInputSeq()));
            case WorldReply.Rejected r ->
                message.setScope(worldScope())
                        .setError(errorBody(r.code()).toBuilder().setRetryAfterMinutes(r.retryAfterMinutes()));
            case WorldReply.KickResult r ->
                message.setScope(worldScope())
                        .setKickResult(com.jeeklee.loft.protocol.v1.KickResult.newBuilder()
                                .setUserId(r.userId()));
            case WorldReply.StudioEntered r ->
                message.setScope(snapshotScope(r.snapshot()))
                        .setStudioEntered(StudioEntered.newBuilder()
                                .setStudio(studioInfo(r.studio()))
                                .setSnapshot(snapshot(r.snapshot())));
            case WorldReply.StudioRedesigned r ->
                message.setScope(snapshotScope(r.snapshot()))
                        .setStudioRedesigned(com.jeeklee.loft.protocol.v1.StudioRedesigned.newBuilder()
                                .setSnapshot(snapshot(r.snapshot())));
            case WorldReply.StudioExited r ->
                message.setScope(snapshotScope(r.snapshot()))
                        .setStudioExited(StudioExited.newBuilder()
                                .setStudioId(r.studioId())
                                .setReason(exitReason(r.reason()))
                                .setBanUntilMs(r.banUntilMs())
                                .setSnapshot(snapshot(r.snapshot())));
            case WorldReply.FloorsChanged r ->
                message.setScope(worldScope()).setFloorsChanged(FloorsChanged.getDefaultInstance());
        }
        return message.build();
    }

    /** A live studio notice for its user (M4 S5): direct, seq 0, world scope. */
    public ServerMessage notice(StudioNotice notice) {
        return ServerMessage.newBuilder()
                .setSeq(0)
                .setScope(worldScope())
                .setStudioNotice(com.jeeklee.loft.protocol.v1.StudioNotice.newBuilder()
                        .setNoticeId(notice.noticeId())
                        .setKind(
                                switch (notice.kind()) {
                                    case APPROVED -> StudioNoticeKind.STUDIO_NOTICE_KIND_APPROVED;
                                    case REJECTED -> StudioNoticeKind.STUDIO_NOTICE_KIND_REJECTED;
                                    case REVOKED -> StudioNoticeKind.STUDIO_NOTICE_KIND_REVOKED;
                                })
                        .setStudioName(notice.studioName())
                        .setReason(Objects.requireNonNullElse(notice.reason(), ""))
                        .setFloorNumber(notice.floorNumber())
                        .setSlot(notice.slot()))
                .build();
    }

    /** A WLD error found by the adapter itself (seq 0, world scope). */
    public ServerMessage error(WorldErrorCode code) {
        return ServerMessage.newBuilder()
                .setSeq(0)
                .setScope(worldScope())
                .setError(errorBody(code))
                .build();
    }

    private Scope scope(FloorId floor) {
        return Scope.newBuilder().setWorldId(worldId).setFloorId(floor.value()).build();
    }

    /** A room broadcast carries the studio scope (floor_id empty), a floor broadcast the floor scope. */
    private Scope broadcastScope(FloorBroadcast broadcast) {
        RoomId room = broadcast.room();
        return room == null ? scope(broadcast.floor()) : studioScope(room.studioId());
    }

    private Scope snapshotScope(FloorSnapshot snapshot) {
        StudioInfo studio = snapshot.studio();
        return studio == null ? scope(snapshot.floor().id()) : studioScope(studio.studioId());
    }

    private Scope studioScope(String studioId) {
        return Scope.newBuilder().setWorldId(worldId).setStudioId(studioId).build();
    }

    private Scope worldScope() {
        return Scope.newBuilder().setWorldId(worldId).build();
    }

    private static Error errorBody(ErrorCode code) {
        return Error.newBuilder()
                .setCode(code.code())
                .setMessage(code.message())
                .build();
    }

    private static Snapshot snapshot(FloorSnapshot snapshot) {
        Snapshot.Builder out = Snapshot.newBuilder()
                .setSeq(snapshot.seq())
                .setSelfUserId(snapshot.self().value())
                .setFloor(floorInfo(snapshot.floor()));
        snapshot.presences().forEach(p -> out.addPresences(presence(p)));
        snapshot.slots().forEach(s -> out.addSlots(slot(s)));
        StudioInfo studio = snapshot.studio();
        if (studio != null) {
            out.setStudio(studioInfo(studio));
        }
        return out.build();
    }

    private static com.jeeklee.loft.protocol.v1.FloorInfo floorInfo(FloorInfo floor) {
        return com.jeeklee.loft.protocol.v1.FloorInfo.newBuilder()
                .setFloorId(floor.id().value())
                .setNumber(floor.number())
                .setMapId(floor.mapId())
                .build();
    }

    private static com.jeeklee.loft.protocol.v1.FloorSummary summary(FloorSummary summary) {
        com.jeeklee.loft.protocol.v1.FloorSummary.Builder out = com.jeeklee.loft.protocol.v1.FloorSummary.newBuilder()
                .setFloorId(summary.floor().id().value())
                .setNumber(summary.floor().number())
                .setOnline(summary.online());
        summary.slots().forEach(s -> out.addSlots(slot(s)));
        return out.build();
    }

    private static com.jeeklee.loft.protocol.v1.StudioSlot slot(StudioSlot slot) {
        return com.jeeklee.loft.protocol.v1.StudioSlot.newBuilder()
                .setState(
                        switch (slot.state()) {
                            case EMPTY -> StudioSlotState.STUDIO_SLOT_STATE_EMPTY;
                            case OCCUPIED -> StudioSlotState.STUDIO_SLOT_STATE_OCCUPIED;
                            case LOCKED -> StudioSlotState.STUDIO_SLOT_STATE_LOCKED;
                        })
                .setName(slot.name())
                .setSlot(slot.slot())
                .setStudioId(slot.studioId())
                .setOnline(slot.online())
                .setPlateColor(slot.plateColor())
                .setIntro(slot.intro())
                .setPhotoVersion(slot.photoVersion())
                .build();
    }

    private static com.jeeklee.loft.protocol.v1.StudioInfo studioInfo(StudioInfo studio) {
        ParticipantId owner = studio.owner();
        return com.jeeklee.loft.protocol.v1.StudioInfo.newBuilder()
                .setStudioId(studio.studioId())
                .setName(studio.name())
                .setDesign(studio.design())
                .setAnnouncementsRevision(studio.announcementsRevision())
                .setOwnerUserId(owner == null ? "" : owner.value())
                .setLocked(studio.locked())
                .setFloorId(studio.floor().value())
                .setSlot(studio.slot())
                .setKind(
                        switch (studio.kind()) {
                            case PUBLIC -> StudioKind.STUDIO_KIND_PUBLIC;
                            case ALLOCATED -> StudioKind.STUDIO_KIND_ALLOCATED;
                        })
                .build();
    }

    private static StudioExitReason exitReason(com.jeeklee.loft.world.domain.model.StudioExitReason reason) {
        return switch (reason) {
            case LEFT -> StudioExitReason.STUDIO_EXIT_REASON_LEFT;
            case CLOSED -> StudioExitReason.STUDIO_EXIT_REASON_CLOSED;
            case KICKED -> StudioExitReason.STUDIO_EXIT_REASON_KICKED;
        };
    }

    private static com.jeeklee.loft.protocol.v1.Presence presence(Presence presence) {
        Profile profile = presence.profile();
        return com.jeeklee.loft.protocol.v1.Presence.newBuilder()
                .setUserId(presence.userId().value())
                .setDisplayName(profile.displayName())
                .setTag(profile.tag())
                .setAppearance(appearance(profile.appearance()))
                .setX(presence.position().x())
                .setY(presence.position().y())
                .setFacing(facing(presence.facing()))
                .setMoving(presence.moving())
                .setAway(presence.away())
                .setSeatId(Objects.requireNonNullElse(presence.seatId(), ""))
                .build();
    }

    private static com.jeeklee.loft.protocol.v1.PositionUpdate position(PositionUpdate update) {
        return com.jeeklee.loft.protocol.v1.PositionUpdate.newBuilder()
                .setUserId(update.userId().value())
                .setX(update.position().x())
                .setY(update.position().y())
                .setFacing(facing(update.facing()))
                .setMoving(update.moving())
                .build();
    }

    private static AvatarAppearance appearance(Appearance appearance) {
        return AvatarAppearance.newBuilder()
                .setSkin(appearance.skin())
                .setHairStyle(appearance.hairStyle())
                .setHairColor(appearance.hairColor())
                .setOutfit(appearance.outfit())
                .setAccessory(appearance.accessory())
                .build();
    }

    private static com.jeeklee.loft.protocol.v1.Facing facing(Facing facing) {
        return switch (facing) {
            case DOWN -> com.jeeklee.loft.protocol.v1.Facing.FACING_DOWN;
            case UP -> com.jeeklee.loft.protocol.v1.Facing.FACING_UP;
            case LEFT -> com.jeeklee.loft.protocol.v1.Facing.FACING_LEFT;
            case RIGHT -> com.jeeklee.loft.protocol.v1.Facing.FACING_RIGHT;
        };
    }

    private static PresenceLeftReason reason(LeaveReason reason) {
        return switch (reason) {
            case DISCONNECTED -> PresenceLeftReason.PRESENCE_LEFT_REASON_DISCONNECTED;
            case FLOOR_CHANGED -> PresenceLeftReason.PRESENCE_LEFT_REASON_FLOOR_CHANGED;
            case REMOVED -> PresenceLeftReason.PRESENCE_LEFT_REASON_REMOVED;
        };
    }

    private static com.jeeklee.loft.protocol.v1.EmoteKind emote(EmoteKind kind) {
        return switch (kind) {
            case THUMBS_UP -> com.jeeklee.loft.protocol.v1.EmoteKind.EMOTE_KIND_THUMBS_UP;
            case LAUGH -> com.jeeklee.loft.protocol.v1.EmoteKind.EMOTE_KIND_LAUGH;
            case WOW -> com.jeeklee.loft.protocol.v1.EmoteKind.EMOTE_KIND_WOW;
            case HEART -> com.jeeklee.loft.protocol.v1.EmoteKind.EMOTE_KIND_HEART;
            case CLAP -> com.jeeklee.loft.protocol.v1.EmoteKind.EMOTE_KIND_CLAP;
            case MUSIC -> com.jeeklee.loft.protocol.v1.EmoteKind.EMOTE_KIND_MUSIC;
        };
    }

    // --- inbound

    /** A decoded world command, or the WLD error to answer instead. Exactly one is set. */
    public record Decoded(
            @Nullable WorldCommand command, @Nullable WorldErrorCode error) {
        static Decoded of(WorldCommand command) {
            return new Decoded(command, null);
        }

        static Decoded rejected(WorldErrorCode error) {
            return new Decoded(null, error);
        }
    }

    /**
     * The world command for a client message other than {@code Ping}, {@code JoinWorld} (the join needs the
     * profile, which the gateway reads) and {@code EnterStudio} (it may need a password check first). Throws {@link
     * IllegalArgumentException} for any other body.
     */
    public static Decoded decode(ClientMessage message, ParticipantId user, ConnectionId connection) {
        return switch (message.getBodyCase()) {
            case MOVE -> {
                var move = message.getMove();
                yield Decoded.of(new WorldCommand.Move(
                        user,
                        connection,
                        new WorldPoint(move.getX(), move.getY()),
                        facingOrNull(move.getFacing()),
                        move.getMoving(),
                        Integer.toUnsignedLong(move.getInputSeq())));
            }
            case USE_ELEVATOR -> {
                String floor = message.getUseElevator().getFloorId();
                yield floor.isBlank()
                        ? Decoded.rejected(WorldErrorCode.UNKNOWN_FLOOR)
                        : Decoded.of(new WorldCommand.UseElevator(user, connection, new FloorId(floor)));
            }
            case SEND_CHAT -> {
                // Checked here too (Minor 6) so a 64 KB text is refused before it is queued to the actor.
                String text = message.getSendChat().getText();
                yield ChatText.parse(text).isEmpty()
                        ? Decoded.rejected(WorldErrorCode.INVALID_CHAT)
                        : Decoded.of(new WorldCommand.SendChat(user, connection, text));
            }
            case SEND_EMOTE -> {
                EmoteKind kind = emoteOrNull(message.getSendEmote().getKind());
                yield kind == null
                        ? Decoded.rejected(WorldErrorCode.INVALID_EMOTE)
                        : Decoded.of(new WorldCommand.SendEmote(user, connection, kind));
            }
            case SIT -> {
                String seat = message.getSit().getSeatId();
                yield seat.isBlank()
                        ? Decoded.rejected(WorldErrorCode.UNKNOWN_SEAT)
                        : Decoded.of(new WorldCommand.Sit(user, connection, seat));
            }
            case TALKBACK_HOLD ->
                Decoded.of(new WorldCommand.TalkbackHold(
                        user, connection, message.getTalkbackHold().getHolding()));
            case SET_TALKBACK_ENABLED ->
                Decoded.of(new WorldCommand.SetTalkbackEnabled(
                        user, connection, message.getSetTalkbackEnabled().getEnabled()));
            case SET_AWAY ->
                Decoded.of(new WorldCommand.SetAway(
                        user, connection, message.getSetAway().getAway()));
            case STAND -> Decoded.of(new WorldCommand.Stand(user, connection));
            case REQUEST_SNAPSHOT -> Decoded.of(new WorldCommand.RequestSnapshot(user, connection));
            case LIST_FLOORS -> Decoded.of(new WorldCommand.ListFloors(connection));
            case KICK_FROM_STUDIO ->
                Decoded.of(new WorldCommand.KickFromStudio(
                        user,
                        connection,
                        new ParticipantId(message.getKickFromStudio().getUserId()),
                        message.getKickFromStudio().getBanMinutes()));
            case LEAVE_STUDIO -> Decoded.of(new WorldCommand.LeaveStudio(user, connection));
            // EnterStudio may need a password check off the actor first (StudioEntry). RequestPlayback is not a world
            // command (M5: answered by the playback adapter).
            case PING,
                    JOIN_WORLD,
                    ENTER_STUDIO,
                    VISIT_FRIEND_STUDIO,
                    VISIT_OWN_STUDIO,
                    REQUEST_PLAYBACK,
                    PERFORM_MARGIN_REPORT,
                    BODY_NOT_SET ->
                throw new IllegalArgumentException("Not a decodable world command: " + message.getBodyCase());
        };
    }

    /** FACING_UNSPECIFIED (and an unknown value) keeps the previous facing (W1, world.proto). */
    private static @Nullable Facing facingOrNull(com.jeeklee.loft.protocol.v1.Facing facing) {
        return switch (facing) {
            case FACING_DOWN -> Facing.DOWN;
            case FACING_UP -> Facing.UP;
            case FACING_LEFT -> Facing.LEFT;
            case FACING_RIGHT -> Facing.RIGHT;
            case FACING_UNSPECIFIED, UNRECOGNIZED -> null;
        };
    }

    private static @Nullable EmoteKind emoteOrNull(com.jeeklee.loft.protocol.v1.EmoteKind kind) {
        return switch (kind) {
            case EMOTE_KIND_THUMBS_UP -> EmoteKind.THUMBS_UP;
            case EMOTE_KIND_LAUGH -> EmoteKind.LAUGH;
            case EMOTE_KIND_WOW -> EmoteKind.WOW;
            case EMOTE_KIND_HEART -> EmoteKind.HEART;
            case EMOTE_KIND_CLAP -> EmoteKind.CLAP;
            case EMOTE_KIND_MUSIC -> EmoteKind.MUSIC;
            case EMOTE_KIND_UNSPECIFIED, UNRECOGNIZED -> null;
        };
    }
}
