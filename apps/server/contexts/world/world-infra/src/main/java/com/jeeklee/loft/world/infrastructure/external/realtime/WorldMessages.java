package com.jeeklee.loft.world.infrastructure.external.realtime;

import com.jeeklee.loft.protocol.v1.AvatarAppearance;
import com.jeeklee.loft.protocol.v1.ChatBubble;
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
import com.jeeklee.loft.protocol.v1.StudioSlotState;
import com.jeeklee.loft.protocol.v1.StudioSlotUpdated;
import com.jeeklee.loft.protocol.v1.StudioUpdated;
import com.jeeklee.loft.protocol.v1.VoiceAudibleSet;
import com.jeeklee.loft.shared.exception.ErrorCode;
import com.jeeklee.loft.world.application.dto.AudibleSet;
import com.jeeklee.loft.world.application.dto.FloorBroadcast;
import com.jeeklee.loft.world.application.dto.RoomId;
import com.jeeklee.loft.world.domain.event.FloorEvent;
import com.jeeklee.loft.world.domain.event.WorldReply;
import com.jeeklee.loft.world.domain.exception.WorldErrorCode;
import com.jeeklee.loft.world.domain.model.common.Facing;
import com.jeeklee.loft.world.domain.model.common.ParticipantId;
import com.jeeklee.loft.world.domain.model.floor.FloorId;
import com.jeeklee.loft.world.domain.model.floor.FloorInfo;
import com.jeeklee.loft.world.domain.model.floor.FloorSnapshot;
import com.jeeklee.loft.world.domain.model.floor.FloorSummary;
import com.jeeklee.loft.world.domain.model.hearing.HearingRange;
import com.jeeklee.loft.world.domain.model.presence.Appearance;
import com.jeeklee.loft.world.domain.model.presence.EmoteKind;
import com.jeeklee.loft.world.domain.model.presence.LeaveReason;
import com.jeeklee.loft.world.domain.model.presence.PositionUpdate;
import com.jeeklee.loft.world.domain.model.presence.Presence;
import com.jeeklee.loft.world.domain.model.presence.Profile;
import com.jeeklee.loft.world.domain.model.studio.StudioInfo;
import com.jeeklee.loft.world.domain.model.studio.StudioSlot;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Protobuf ↔ world mapping, the only place that knows both (CONTEXT_MAP: the world never sees generated types).
 *
 * <p>Outbound: a floor broadcast keeps its floor seq and carries {@code Scope{world_id, floor_id}}; a direct reply has
 * {@code seq = 0} (ADR-0004), a Snapshot/FloorChanged reply the scope of its (new) floor, every other reply the world
 * scope only. M4: a room broadcast (and a room snapshot, StudioEntered) carries {@code Scope{world_id, studio_id}};
 * StudioExited carries the scope of the floor returned to. Inbound decoding lives in world API and validation in world app.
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

    public ServerMessage performState(com.jeeklee.loft.world.application.dto.PerformState state) {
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
            case FloorEvent.StudioNeonChanged e ->
                message.setStudioNeonChanged(com.jeeklee.loft.protocol.v1.StudioNeonChanged.newBuilder()
                        .setNeon(neon(e.neon())));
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
                .setCode(code.getCode())
                .setMessage(code.getMessage())
                .build();
    }

    private static com.jeeklee.loft.protocol.v1.StudioNeon neon(
            com.jeeklee.loft.world.domain.model.studio.StudioNeon neon) {
        return com.jeeklee.loft.protocol.v1.StudioNeon.newBuilder()
                .setStudioId(neon.studioId())
                .setSign(
                        switch (neon.sign()) {
                            case OFF -> com.jeeklee.loft.protocol.v1.NeonSign.NEON_SIGN_OFF;
                            case LISTEN -> com.jeeklee.loft.protocol.v1.NeonSign.NEON_SIGN_LISTEN;
                            case LIVE -> com.jeeklee.loft.protocol.v1.NeonSign.NEON_SIGN_LIVE;
                        })
                .build();
    }

    private static Snapshot snapshot(FloorSnapshot snapshot) {
        Snapshot.Builder out = Snapshot.newBuilder()
                .setSeq(snapshot.seq())
                .setSelfUserId(snapshot.self().value())
                .setFloor(floorInfo(snapshot.floor()));
        snapshot.presences().forEach(p -> out.addPresences(presence(p)));
        snapshot.slots().forEach(s -> out.addSlots(slot(s)));
        snapshot.neons().forEach(n -> out.addNeons(neon(n)));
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

    private static StudioExitReason exitReason(com.jeeklee.loft.world.domain.model.studio.StudioExitReason reason) {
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
}
