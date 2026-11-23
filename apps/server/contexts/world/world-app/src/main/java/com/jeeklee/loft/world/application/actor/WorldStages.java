package com.jeeklee.loft.world.application.actor;

import com.jeeklee.loft.world.application.actor.WorldActor.FloorState;
import com.jeeklee.loft.world.application.actor.WorldActor.Member;
import com.jeeklee.loft.world.application.command.WorldCommand;
import com.jeeklee.loft.world.application.port.PerformState;
import com.jeeklee.loft.world.application.port.StageChange;
import com.jeeklee.loft.world.domain.event.FloorEvent;
import com.jeeklee.loft.world.domain.event.WorldReply;
import com.jeeklee.loft.world.domain.model.presence.ConnectionId;
import com.jeeklee.loft.world.domain.model.common.Facing;
import com.jeeklee.loft.world.domain.model.common.ParticipantId;
import com.jeeklee.loft.world.domain.model.presence.Presence;
import com.jeeklee.loft.world.domain.model.stage.Stage;
import com.jeeklee.loft.world.domain.model.common.WorldPoint;
import com.jeeklee.loft.world.domain.service.MoveBudget;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import org.jspecify.annotations.Nullable;

/** Stage commands and effects, invoked only by the world actor on its mailbox. */
final class WorldStages {
    private static final System.Logger LOG = System.getLogger(WorldStages.class.getName());
    private final boolean perform;
    private final Clock clock;
    private final Stages stages;
    private final Map<String, FloorState> rooms;
    private final Map<ParticipantId, Member> members;
    private final BiConsumer<ConnectionId, WorldReply> reply;
    private final BiConsumer<FloorState, FloorEvent> broadcast;
    private final Consumer<PerformState> emit;
    private final Consumer<StageChange> changes;

    WorldStages(
            boolean perform,
            Clock clock,
            Map<String, FloorState> rooms,
            Map<ParticipantId, Member> members,
            BiConsumer<ConnectionId, WorldReply> reply,
            BiConsumer<FloorState, FloorEvent> broadcast,
            Consumer<PerformState> emit,
            Consumer<StageChange> changes) {
        this.perform = perform;
        this.clock = clock;
        this.stages = new Stages(clock.millis());
        this.rooms = rooms;
        this.members = members;
        this.reply = reply;
        this.broadcast = broadcast;
        this.emit = emit;
        this.changes = changes;
    }

    void baseline(FloorState room, ConnectionId connection) {
        if (perform) publishStage(room, List.of(connection));
    }

    @Nullable
    Stage stageOf(FloorState room) {
        return perform && room.room != null ? stages.get(room.room.studioId()) : null;
    }

    boolean isPerformer(Member member) {
        Stage stage = stageOf(member.floor);
        return stage != null && stage.performer().equals(member.presence.userId());
    }

    void beginStage(WorldCommand.BeginStage c, Instant now) {
        if (!perform) return;
        FloorState room = rooms.get(c.studioId());
        Member member = members.get(c.performer());
        if (room == null || member == null || member.floor != room) {
            LOG.log(System.Logger.Level.DEBUG, "Ignoring beginStage: performer is outside the room");
            return;
        }
        Stage previous = stages.get(c.studioId());
        if (previous != null && previous.itemId().equals(c.itemId())) return;
        WorldPoint target = Stages.boothTarget(room.map).orElse(null);
        if (target == null) return;
        if (previous != null) endStage(c.studioId(), previous.itemId(), now);
        Presence p = member.presence;
        stages.put(c.studioId(), new Stage(c.itemId(), c.performer(), p.position(), p.facing(), true, Map.of()));
        changes.accept(new StageChange(StageChange.Kind.BEGAN, c.studioId(), c.itemId(), c.performer()));
        place(member, target, p.facing(), now);
        stageChanged(room);
    }

    /** Keep the performance, but both its booth and eventual return point belong to the new map (M18 R17). */
    void relayout(FloorState room, Instant now) {
        Stage stage = stageOf(room);
        if (stage == null) return;
        String studioId = Objects.requireNonNull(room.room).studioId();
        stages.put(
                studioId,
                new Stage(
                        stage.itemId(),
                        stage.performer(),
                        room.map.spawns().getFirst(),
                        stage.savedFacing(),
                        stage.talkbackEnabled(),
                        stage.holders()));
        WorldPoint target = Stages.boothTarget(room.map).orElse(null);
        if (target == null) {
            endStage(studioId, stage.itemId(), now);
            return;
        }
        Member performer = members.get(stage.performer());
        if (performer != null && performer.floor == room) place(performer, target, performer.presence.facing(), now);
        stageChanged(room);
    }

    void endStage(String studioId, String itemId, Instant now) {
        if (!perform) return;
        Stage stage = stages.get(studioId);
        if (stage == null || !stage.itemId().equals(itemId)) return;
        stages.remove(studioId);
        ended(studioId, stage);
        FloorState room = rooms.get(studioId);
        Member member = members.get(stage.performer());
        if (room != null) {
            if (member != null && member.floor == room) place(member, stage.savedSpot(), stage.savedFacing(), now);
            stageChanged(room);
        }
    }

    void place(Member member, WorldPoint point, Facing facing, Instant now) {
        FloorState room = member.floor;
        if (member.presence.seated()) broadcast.accept(room, new FloorEvent.SitState(member.presence.userId(), null));
        member.presence = member.presence.standing().movedTo(point, facing, false);
        member.budget = MoveBudget.empty(now);
        room.dirty.add(member);
        room.hearingChanged = true;
        if (member.connection != null) reply.accept(member.connection, new WorldReply.StageMove(point, facing));
    }

    @Nullable
    Member stageCaller(ParticipantId user, ConnectionId connection) {
        Member member = members.get(user);
        return perform && member != null && connection.equals(member.connection) ? member : null;
    }

    void talkback(WorldCommand.TalkbackHold c, Instant now) {
        Member member = stageCaller(c.userId(), c.connection());
        if (member == null) {
            LOG.log(System.Logger.Level.DEBUG, "Ignoring talkback: no current stage client");
            return;
        }
        Stage stage = stageOf(member.floor);
        if (stage == null || stage.performer().equals(c.userId())) {
            LOG.log(System.Logger.Level.DEBUG, "Ignoring talkback: no listener stage");
            return;
        }
        changeStage(member.floor, stage.hold(c.userId(), c.holding(), now));
    }

    void setTalkback(WorldCommand.SetTalkbackEnabled c) {
        Member member = stageCaller(c.userId(), c.connection());
        if (member == null || !isPerformer(member)) {
            LOG.log(System.Logger.Level.DEBUG, "Ignoring setTalkbackEnabled: not the performer");
            return;
        }
        Stage stage = Objects.requireNonNull(stageOf(member.floor));
        changeStage(member.floor, stage.talkback(c.enabled()));
    }

    void changeStage(FloorState room, Stage next) {
        String id = Objects.requireNonNull(room.room).studioId();
        if (!next.equals(stages.get(id))) {
            stages.put(id, next);
            stageChanged(room);
        }
    }

    void expireTalkback(Instant now) {
        if (!perform) return;
        for (FloorState room : rooms.values()) {
            Stage stage = stageOf(room);
            if (stage != null) changeStage(room, stage.expire(now));
        }
    }

    void releaseHolder(Member member, Instant now) {
        Stage stage = stageOf(member.floor);
        if (stage != null) changeStage(member.floor, stage.hold(member.presence.userId(), false, now));
    }

    void stageDisconnected(Member member, Instant now) {
        Stage stage = stageOf(member.floor);
        if (stage == null) return;
        if (isPerformer(member)) stageChanged(member.floor);
        else changeStage(member.floor, stage.hold(member.presence.userId(), false, now));
    }

    void stageDeparted(Member member) {
        Stage stage = stageOf(member.floor);
        if (stage == null) return;
        if (isPerformer(member)) {
            String studioId = Objects.requireNonNull(member.floor.room).studioId();
            stages.remove(studioId);
            ended(studioId, stage);
            stageChanged(member.floor);
        } else changeStage(member.floor, stage.hold(member.presence.userId(), false, clock.instant()));
    }

    /** Every removal of a stage reports it, so the perform alerts end whatever dropped it (M22 FWS, serverB I2). */
    private void ended(String studioId, Stage stage) {
        changes.accept(new StageChange(StageChange.Kind.ENDED, studioId, stage.itemId(), stage.performer()));
    }

    void stageChanged(FloorState room) {
        if (!perform || room.room == null) return;
        room.hearingChanged = true;
        List<ConnectionId> recipients = room.members.values().stream()
                .map(m -> m.connection)
                .filter(Objects::nonNull)
                .toList();
        publishStage(room, recipients);
    }

    void publishStage(FloorState room, List<ConnectionId> recipients) {
        String id = Objects.requireNonNull(room.room).studioId();
        Stage stage = stageOf(room);
        Member performer = stage == null ? null : room.members.get(stage.performer());
        emit.accept(new PerformState(
                id,
                stages.nextVersion(id),
                stage == null ? "" : stage.itemId(),
                stage == null ? "" : stage.performer().value(),
                stage != null && stage.talkbackEnabled(),
                stage == null ? Set.of() : stage.holders().keySet(),
                performer != null && performer.connection != null,
                recipients));
    }
}
