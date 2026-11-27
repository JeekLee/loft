package com.jeeklee.loft.api.realtime;

import com.jeeklee.loft.world.application.dto.*;
import com.jeeklee.loft.world.application.port.*;
import com.jeeklee.loft.world.application.service.WorldFacade;
import com.jeeklee.loft.world.domain.model.common.*;
import com.jeeklee.loft.world.domain.model.floor.*;
import com.jeeklee.loft.world.domain.model.presence.*;
import com.jeeklee.loft.world.domain.model.studio.*;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.function.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Temporary PR 5 protocol adapter. Owns no actor, host threads, lifecycle or settings. */
@Component
@RequiredArgsConstructor
public class WorldRealtime {
    private final WorldFacade worldFacade;
    private final WorldDelivery worldDelivery;

    public void tell(WorldCommand command) {
        worldFacade.tell(Inputs.fromCommand(command));
    }

    public boolean offer(WorldCommand command) {
        return worldFacade.offer(Inputs.fromCommand(command));
    }

    public WorldFacade.Prepared prepare(WorldCommand command) {
        return worldFacade.prepare(Inputs.fromCommand(command));
    }

    public WorldOutbound outbound() {
        return worldDelivery.outbound();
    }

    public WorldMessages messages() {
        return worldDelivery.messages();
    }

    public String worldId() {
        return worldFacade.worldId();
    }

    public void onJoinRefused(BiConsumer<ParticipantId, ConnectionId> listener) {
        worldDelivery.onJoinRefused(listener);
    }

    public void onBaseline(BiConsumer<ParticipantId, ConnectionId> listener) {
        worldDelivery.onBaseline(listener);
    }

    public void onStageChange(Consumer<StageChange> listener) {
        worldDelivery.onStageChange(listener);
    }

    public AudienceDirectory audience() {
        return new AudienceDirectory() {
            @Override
            public Optional<AudienceSpace> spaceOf(ParticipantId user) {
                return worldFacade.spaceOf(user.value()).map(WorldRealtime::space);
            }

            @Override
            public Set<ParticipantId> members(AudienceSpace at) {
                return worldFacade.members(space(at)).stream()
                        .map(ParticipantId::new)
                        .collect(java.util.stream.Collectors.toUnmodifiableSet());
            }

            @Override
            public Set<ConnectionId> connections(AudienceSpace at) {
                return worldFacade.connections(space(at)).stream()
                        .map(ConnectionId::new)
                        .collect(java.util.stream.Collectors.toUnmodifiableSet());
            }

            @Override
            public FloorId hallFloor() {
                return new FloorId(worldFacade.hallFloor());
            }
        };
    }

    public OccupancyFeed occupancy() {
        return listener -> worldFacade.onOccupancy((at, occupied) -> listener.occupancyChanged(space(at), occupied));
    }

    public RoomMembership roomMembership() {
        return user -> worldFacade.roomOf(user.value()).map(RoomId::new);
    }

    private static WorldInput.Space space(AudienceSpace at) {
        return new WorldInput.Space(
                at instanceof AudienceSpace.Room room ? room.room().studioId() : null);
    }

    private static AudienceSpace space(WorldInput.Space at) {
        return at.studioId() == null ? new AudienceSpace.Hall() : new AudienceSpace.Room(new RoomId(at.studioId()));
    }

    private static final class Inputs {
        static WorldInput fromCommand(WorldCommand command) {
            return switch (command) {
                case WorldCommand.PrepareStudioEntry c ->
                    new WorldInput.PrepareStudioEntry(
                            c.userId().value(), c.connection().value(), c.ready());
                case WorldCommand.KickFromStudio c ->
                    new WorldInput.KickFromStudio(
                            c.userId().value(),
                            c.connection().value(),
                            c.target().value(),
                            c.banMinutes());
                case WorldCommand.KickPersisted c ->
                    new WorldInput.KickPersisted(
                            (WorldInput.KickFromStudio) fromCommand(c.request()),
                            c.studioId(),
                            c.attempt(),
                            c.banUntilMs(),
                            c.success());
                case WorldCommand.Join c ->
                    new WorldInput.Join(
                            c.userId().value(),
                            toData(c.profile()),
                            c.connection().value(),
                            c.blocked() == null
                                    ? null
                                    : c.blocked().stream()
                                            .map(value -> value.value())
                                            .collect(java.util.stream.Collectors.toUnmodifiableSet()));
                case WorldCommand.SetAway c ->
                    new WorldInput.SetAway(c.userId().value(), c.connection().value(), c.away());
                case WorldCommand.Disconnect c ->
                    new WorldInput.Disconnect(c.userId().value(), c.connection().value(), c.leaving(), c.revoked());
                case WorldCommand.Leave c -> new WorldInput.Leave(c.userId().value());
                case WorldCommand.Move c ->
                    new WorldInput.Move(
                            c.userId().value(),
                            c.connection().value(),
                            new WorldInput.Point(c.position().x(), c.position().y()),
                            c.facing() == null ? null : c.facing().name(),
                            c.moving(),
                            c.inputSeq());
                case WorldCommand.UseElevator c ->
                    new WorldInput.UseElevator(
                            c.userId().value(),
                            c.connection().value(),
                            c.floor().value());
                case WorldCommand.SendChat c ->
                    new WorldInput.SendChat(c.userId().value(), c.connection().value(), c.text());
                case WorldCommand.SendEmote c ->
                    new WorldInput.SendEmote(
                            c.userId().value(), c.connection().value(), c.kind().name());
                case WorldCommand.Sit c ->
                    new WorldInput.Sit(c.userId().value(), c.connection().value(), c.seatId());
                case WorldCommand.Stand c ->
                    new WorldInput.Stand(c.userId().value(), c.connection().value());
                case WorldCommand.RequestSnapshot c ->
                    new WorldInput.RequestSnapshot(
                            c.userId().value(), c.connection().value());
                case WorldCommand.ListFloors c ->
                    new WorldInput.ListFloors(c.connection().value());
                case WorldCommand.UpdateProfile c ->
                    new WorldInput.UpdateProfile(c.userId().value(), toData(c.profile()));
                case WorldCommand.SetBlocks c ->
                    new WorldInput.SetBlocks(
                            c.userId().value(),
                            c.blocked().stream()
                                    .map(value -> value.value())
                                    .collect(java.util.stream.Collectors.toUnmodifiableSet()));
                case WorldCommand.AddBlock c ->
                    new WorldInput.AddBlock(c.blocker().value(), c.blocked().value());
                case WorldCommand.RemoveBlock c ->
                    new WorldInput.RemoveBlock(c.blocker().value(), c.blocked().value());
                case WorldCommand.Locate c ->
                    new WorldInput.Locate(
                            c.participants().stream()
                                    .map(value -> value.value())
                                    .collect(java.util.stream.Collectors.toUnmodifiableSet()),
                            locateAnswer(c.answer()));
                case WorldCommand.LoadDirectory c ->
                    new WorldInput.LoadDirectory(
                            c.studios().stream()
                                    .map(value -> toData(value))
                                    .collect(java.util.stream.Collectors.toUnmodifiableList()),
                            c.floors().stream()
                                    .map(value -> value.value())
                                    .collect(java.util.stream.Collectors.toUnmodifiableList()));
                case WorldCommand.StudioChanged c -> new WorldInput.StudioChanged(toData(c.studio()));
                case WorldCommand.StudioClosed c -> new WorldInput.StudioClosed(c.studioId());
                case WorldCommand.FloorAdded c ->
                    new WorldInput.FloorAdded(c.floor().value());
                case WorldCommand.EnterStudio c ->
                    new WorldInput.EnterStudio(
                            c.userId().value(), c.connection().value(), c.studioId(), c.grant());
                case WorldCommand.VisitStudio c ->
                    new WorldInput.VisitStudio(
                            c.userId().value(), c.connection().value(), c.studioId(), c.grant());
                case WorldCommand.LeaveStudio c ->
                    new WorldInput.LeaveStudio(
                            c.userId().value(), c.connection().value());
                case WorldCommand.BeginStage c ->
                    new WorldInput.BeginStage(
                            c.studioId(), c.itemId(), c.performer().value());
                case WorldCommand.SetStudioSign c ->
                    new WorldInput.SetStudioSign(c.studioId(), c.sign().name());
                case WorldCommand.EndStage c -> new WorldInput.EndStage(c.studioId(), c.itemId());
                case WorldCommand.TalkbackHold c ->
                    new WorldInput.TalkbackHold(
                            c.userId().value(), c.connection().value(), c.holding());
                case WorldCommand.SetTalkbackEnabled c ->
                    new WorldInput.SetTalkbackEnabled(
                            c.userId().value(), c.connection().value(), c.enabled());
                case WorldCommand.Tick c -> new WorldInput.Tick();
                case WorldCommand.PeriodicCheck c -> new WorldInput.PeriodicCheck();
            };
        }

        static WorldInput.ProfileData toData(Profile d) {
            var a = d.appearance();
            return new WorldInput.ProfileData(
                    d.displayName(), d.tag(), a.skin(), a.hairStyle(), a.hairColor(), a.outfit(), a.accessory());
        }

        static WorldInput.StudioData toData(StudioEntry d) {
            var i = d.info();
            return new WorldInput.StudioData(
                    i.studioId(),
                    i.name(),
                    i.owner() == null ? null : i.owner().value(),
                    i.locked(),
                    i.floor().value(),
                    i.slot(),
                    i.kind().name(),
                    i.plateColor(),
                    i.intro(),
                    i.photoVersion(),
                    i.design(),
                    i.announcementsRevision(),
                    d.lockVersion());
        }

        static CompletableFuture<Map<String, WorldInput.Location>> locateAnswer(
                CompletableFuture<Map<ParticipantId, Whereabouts>> answer) {
            var primitive = new CompletableFuture<Map<String, WorldInput.Location>>();
            var unused = primitive.thenAccept(found -> {
                var result = new HashMap<ParticipantId, Whereabouts>();
                found.forEach((id, at) -> result.put(
                        new ParticipantId(id),
                        new Whereabouts(
                                new FloorId(at.floor()),
                                at.room() == null ? null : new RoomId(at.room()),
                                new WorldPoint(at.position().x(), at.position().y()),
                                at.connected(),
                                at.away(),
                                at.performing() == null
                                        ? null
                                        : new Whereabouts.Performing(
                                                at.performing().floor(),
                                                at.performing().slot()))));
                answer.complete(Map.copyOf(result));
            });
            return primitive;
        }
    }
}
