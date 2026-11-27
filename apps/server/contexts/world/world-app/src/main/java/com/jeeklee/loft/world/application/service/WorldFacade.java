package com.jeeklee.loft.world.application.service;

import com.jeeklee.loft.world.application.dto.*;
import com.jeeklee.loft.world.application.port.WorldExecution;
import com.jeeklee.loft.world.domain.model.common.*;
import com.jeeklee.loft.world.domain.model.floor.*;
import com.jeeklee.loft.world.domain.model.presence.*;
import com.jeeklee.loft.world.domain.model.studio.*;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** Inbound facade with primitive commands and published-copy queries; never performs I/O on the actor thread. */
@Service
@RequiredArgsConstructor
public class WorldFacade {
    private final WorldExecution worldExecution;

    public void tell(WorldInput input) {
        prepare(input).tell();
    }

    public boolean offer(WorldInput input) {
        return prepare(input).offer();
    }

    /** Parse and copy before acquiring caller locks; the returned handle only enqueues the prepared command. */
    public Prepared prepare(WorldInput input) {
        WorldCommand command = Mapping.toCommand(input);
        return new Prepared() {
            @Override
            public void tell() {
                worldExecution.tell(command);
            }

            @Override
            public boolean offer() {
                return worldExecution.offer(command);
            }
        };
    }

    /** Opaque command with no actor/domain payload exposed to callers. */
    public interface Prepared {
        void tell();

        boolean offer();
    }

    public String worldId() {
        return worldExecution.worldId();
    }

    public String hallFloor() {
        return worldExecution.audience().hallFloor().value();
    }

    public Optional<WorldInput.Space> spaceOf(String user) {
        return worldExecution.audience().spaceOf(new ParticipantId(user)).map(WorldFacade::space);
    }

    public Set<String> members(WorldInput.Space space) {
        return worldExecution.audience().members(space(space)).stream()
                .map(ParticipantId::value)
                .collect(java.util.stream.Collectors.toUnmodifiableSet());
    }

    public Set<String> connections(WorldInput.Space space) {
        return worldExecution.audience().connections(space(space)).stream()
                .map(id -> id.value())
                .collect(java.util.stream.Collectors.toUnmodifiableSet());
    }

    public Optional<String> roomOf(String user) {
        return worldExecution.roomMembership().roomOf(new ParticipantId(user)).map(room -> room.studioId());
    }

    public void onOccupancy(java.util.function.BiConsumer<WorldInput.Space, Boolean> listener) {
        worldExecution.occupancy().subscribe((at, occupied) -> listener.accept(space(at), occupied));
    }

    private static WorldInput.Space space(AudienceSpace at) {
        return new WorldInput.Space(
                at instanceof AudienceSpace.Room room ? room.room().studioId() : null);
    }

    private static AudienceSpace space(WorldInput.Space at) {
        return at.studioId() == null
                ? new AudienceSpace.Hall()
                : new AudienceSpace.Room(new com.jeeklee.loft.world.application.dto.RoomId(at.studioId()));
    }

    private static final class Mapping {
        static WorldCommand toCommand(WorldInput input) {
            return switch (input) {
                case WorldInput.PrepareStudioEntry c ->
                    new WorldCommand.PrepareStudioEntry(
                            new ParticipantId(c.userId()), new ConnectionId(c.connection()), c.ready());
                case WorldInput.KickFromStudio c ->
                    new WorldCommand.KickFromStudio(
                            new ParticipantId(c.userId()),
                            new ConnectionId(c.connection()),
                            new ParticipantId(c.target()),
                            c.banMinutes());
                case WorldInput.KickPersisted c ->
                    new WorldCommand.KickPersisted(
                            (WorldCommand.KickFromStudio) toCommand(c.request()),
                            c.studioId(),
                            c.attempt(),
                            c.banUntilMs(),
                            c.success());
                case WorldInput.Join c ->
                    new WorldCommand.Join(
                            new ParticipantId(c.userId()),
                            fromData(c.profile()),
                            new ConnectionId(c.connection()),
                            c.blocked() == null
                                    ? null
                                    : c.blocked().stream()
                                            .map(value -> new ParticipantId(value))
                                            .collect(java.util.stream.Collectors.toUnmodifiableSet()));
                case WorldInput.SetAway c ->
                    new WorldCommand.SetAway(new ParticipantId(c.userId()), new ConnectionId(c.connection()), c.away());
                case WorldInput.Disconnect c ->
                    new WorldCommand.Disconnect(
                            new ParticipantId(c.userId()), new ConnectionId(c.connection()), c.leaving(), c.revoked());
                case WorldInput.Leave c -> new WorldCommand.Leave(new ParticipantId(c.userId()));
                case WorldInput.Move c ->
                    new WorldCommand.Move(
                            new ParticipantId(c.userId()),
                            new ConnectionId(c.connection()),
                            new WorldPoint(c.position().x(), c.position().y()),
                            c.facing() == null ? null : Facing.valueOf(c.facing()),
                            c.moving(),
                            c.inputSeq());
                case WorldInput.UseElevator c ->
                    new WorldCommand.UseElevator(
                            new ParticipantId(c.userId()), new ConnectionId(c.connection()), new FloorId(c.floor()));
                case WorldInput.SendChat c ->
                    new WorldCommand.SendChat(
                            new ParticipantId(c.userId()), new ConnectionId(c.connection()), c.text());
                case WorldInput.SendEmote c ->
                    new WorldCommand.SendEmote(
                            new ParticipantId(c.userId()),
                            new ConnectionId(c.connection()),
                            EmoteKind.valueOf(c.kind()));
                case WorldInput.Sit c ->
                    new WorldCommand.Sit(new ParticipantId(c.userId()), new ConnectionId(c.connection()), c.seatId());
                case WorldInput.Stand c ->
                    new WorldCommand.Stand(new ParticipantId(c.userId()), new ConnectionId(c.connection()));
                case WorldInput.RequestSnapshot c ->
                    new WorldCommand.RequestSnapshot(new ParticipantId(c.userId()), new ConnectionId(c.connection()));
                case WorldInput.ListFloors c -> new WorldCommand.ListFloors(new ConnectionId(c.connection()));
                case WorldInput.UpdateProfile c ->
                    new WorldCommand.UpdateProfile(new ParticipantId(c.userId()), fromData(c.profile()));
                case WorldInput.SetBlocks c ->
                    new WorldCommand.SetBlocks(
                            new ParticipantId(c.userId()),
                            c.blocked().stream()
                                    .map(value -> new ParticipantId(value))
                                    .collect(java.util.stream.Collectors.toUnmodifiableSet()));
                case WorldInput.AddBlock c ->
                    new WorldCommand.AddBlock(new ParticipantId(c.blocker()), new ParticipantId(c.blocked()));
                case WorldInput.RemoveBlock c ->
                    new WorldCommand.RemoveBlock(new ParticipantId(c.blocker()), new ParticipantId(c.blocked()));
                case WorldInput.Locate c ->
                    new WorldCommand.Locate(
                            c.participants().stream()
                                    .map(value -> new ParticipantId(value))
                                    .collect(java.util.stream.Collectors.toUnmodifiableSet()),
                            locateAnswer(c.answer()));
                case WorldInput.LoadDirectory c ->
                    new WorldCommand.LoadDirectory(
                            c.studios().stream()
                                    .map(value -> fromData(value))
                                    .collect(java.util.stream.Collectors.toUnmodifiableList()),
                            c.floors().stream()
                                    .map(value -> new FloorId(value))
                                    .collect(java.util.stream.Collectors.toUnmodifiableList()));
                case WorldInput.StudioChanged c -> new WorldCommand.StudioChanged(fromData(c.studio()));
                case WorldInput.StudioClosed c -> new WorldCommand.StudioClosed(c.studioId());
                case WorldInput.FloorAdded c -> new WorldCommand.FloorAdded(new FloorId(c.floor()));
                case WorldInput.EnterStudio c ->
                    new WorldCommand.EnterStudio(
                            new ParticipantId(c.userId()), new ConnectionId(c.connection()), c.studioId(), c.grant());
                case WorldInput.VisitStudio c ->
                    new WorldCommand.VisitStudio(
                            new ParticipantId(c.userId()), new ConnectionId(c.connection()), c.studioId(), c.grant());
                case WorldInput.LeaveStudio c ->
                    new WorldCommand.LeaveStudio(new ParticipantId(c.userId()), new ConnectionId(c.connection()));
                case WorldInput.BeginStage c ->
                    new WorldCommand.BeginStage(c.studioId(), c.itemId(), new ParticipantId(c.performer()));
                case WorldInput.SetStudioSign c ->
                    new WorldCommand.SetStudioSign(
                            c.studioId(), com.jeeklee.loft.world.domain.model.studio.NeonSign.valueOf(c.sign()));
                case WorldInput.EndStage c -> new WorldCommand.EndStage(c.studioId(), c.itemId());
                case WorldInput.TalkbackHold c ->
                    new WorldCommand.TalkbackHold(
                            new ParticipantId(c.userId()), new ConnectionId(c.connection()), c.holding());
                case WorldInput.SetTalkbackEnabled c ->
                    new WorldCommand.SetTalkbackEnabled(
                            new ParticipantId(c.userId()), new ConnectionId(c.connection()), c.enabled());
                case WorldInput.Tick c -> new WorldCommand.Tick();
                case WorldInput.PeriodicCheck c -> new WorldCommand.PeriodicCheck();
            };
        }

        static Profile fromData(WorldInput.ProfileData d) {
            return new Profile(
                    d.displayName(),
                    d.tag(),
                    new Appearance(d.skin(), d.hairStyle(), d.hairColor(), d.outfit(), d.accessory()));
        }

        static StudioEntry fromData(WorldInput.StudioData d) {
            return new StudioEntry(
                    new StudioInfo(
                            d.studioId(),
                            d.name(),
                            d.owner() == null ? null : new ParticipantId(d.owner()),
                            d.locked(),
                            new FloorId(d.floor()),
                            d.slot(),
                            StudioKind.valueOf(d.kind()),
                            d.plateColor(),
                            d.intro(),
                            d.photoVersion(),
                            d.design(),
                            d.announcementsRevision()),
                    d.lockVersion());
        }

        static WorldInput.Location toData(Whereabouts d) {
            return new WorldInput.Location(
                    d.floor().value(),
                    d.room() == null ? null : d.room().studioId(),
                    new WorldInput.Point(d.position().x(), d.position().y()),
                    d.connected(),
                    d.away(),
                    d.performing() == null
                            ? null
                            : new WorldInput.Performing(
                                    d.performing().floor(), d.performing().slot()));
        }

        static CompletableFuture<Map<ParticipantId, Whereabouts>> locateAnswer(
                CompletableFuture<Map<String, WorldInput.Location>> answer) {
            var internal = new CompletableFuture<Map<ParticipantId, Whereabouts>>();
            var unused = internal.thenAccept(found -> {
                var result = new HashMap<String, WorldInput.Location>();
                found.forEach((id, at) -> result.put(id.value(), toData(at)));
                answer.complete(Map.copyOf(result));
            });
            return internal;
        }
    }
}
