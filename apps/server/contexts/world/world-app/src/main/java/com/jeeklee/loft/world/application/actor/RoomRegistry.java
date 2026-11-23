package com.jeeklee.loft.world.application.actor;

import com.jeeklee.loft.world.application.port.AudienceDirectory;
import com.jeeklee.loft.world.application.port.AudienceSpace;
import com.jeeklee.loft.world.application.port.OccupancyFeed;
import com.jeeklee.loft.world.application.port.RoomId;
import com.jeeklee.loft.world.application.port.RoomMembership;
import com.jeeklee.loft.world.domain.model.common.ParticipantId;
import com.jeeklee.loft.world.domain.model.floor.FloorId;
import com.jeeklee.loft.world.domain.model.presence.ConnectionId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;

/**
 * What outlives a studio room inside the world actor (M4): the last seq of every room that emptied, so a reopened room
 * keeps counting from there. Ruling R25: room seqs are monotonic per studio id for the life of the process, so a seq
 * is never forgotten, not even when the studio closes (public studio ids come back; one long per studio ever opened).
 * It also holds the published room membership.
 *
 * <p>{@link RoomMembership} is read from other threads (voice, M3). The actor publishes an immutable copy after every
 * command that changed who is in which room, so readers never touch actor state and always see a whole map.
 *
 * <p>M5 P6: the same copy is the {@link AudienceDirectory} (rooms and the hall, with live connections) and drives the
 * {@link OccupancyFeed}: each publish compares the occupied spaces with the previous copy and hands every change to
 * the listeners on {@code occupancyEvents} (never the actor thread in production), emptied spaces before filled ones.
 */
final class RoomRegistry implements RoomMembership, AudienceDirectory {

    private static final System.Logger LOG = System.getLogger(RoomRegistry.class.getName());

    /** Actor thread only. */
    private final Map<String, Long> lastSeqs = new HashMap<>();

    private final Executor occupancyEvents;
    private final FloorId hallFloor;
    private final List<OccupancyFeed.OccupancyListener> listeners = new CopyOnWriteArrayList<>();

    private volatile Copy published = Copy.EMPTY;

    RoomRegistry(Executor occupancyEvents, FloorId hallFloor) {
        this.occupancyEvents = occupancyEvents;
        this.hallFloor = hallFloor;
    }

    /** The seq a room reopening now starts from (0 for a studio never opened). */
    long seqOf(String studioId) {
        return lastSeqs.getOrDefault(studioId, 0L);
    }

    /** Called when a room empties and is dropped. */
    void remember(String studioId, long seq) {
        lastSeqs.put(studioId, seq);
    }

    /**
     * Publishes who is where (actor thread). {@code spaces}: everyone in a room or in the hall, grace included;
     * {@code connections}: the live connection of each of them who has one.
     */
    void publish(Map<ParticipantId, AudienceSpace> spaces, Map<ParticipantId, ConnectionId> connections) {
        Map<AudienceSpace, Set<ParticipantId>> members = new LinkedHashMap<>();
        Map<AudienceSpace, Set<ConnectionId>> live = new LinkedHashMap<>();
        for (Map.Entry<ParticipantId, AudienceSpace> entry : spaces.entrySet()) {
            members.computeIfAbsent(entry.getValue(), s -> new LinkedHashSet<>())
                    .add(entry.getKey());
            ConnectionId connection = connections.get(entry.getKey());
            if (connection != null) {
                live.computeIfAbsent(entry.getValue(), s -> new LinkedHashSet<>())
                        .add(connection);
            }
        }
        Copy previous = published;
        Copy next = new Copy(Map.copyOf(spaces), freeze(members), freeze(live));
        published = next;
        List<AudienceSpace> emptied = new ArrayList<>();
        List<AudienceSpace> filled = new ArrayList<>();
        for (AudienceSpace space : previous.members().keySet()) {
            if (!next.members().containsKey(space)) {
                emptied.add(space);
            }
        }
        for (AudienceSpace space : members.keySet()) {
            if (!previous.members().containsKey(space)) {
                filled.add(space);
            }
        }
        emptied.forEach(space -> tell(space, false));
        filled.forEach(space -> tell(space, true));
    }

    void subscribe(OccupancyFeed.OccupancyListener listener) {
        listeners.add(listener);
    }

    @Override
    public Optional<RoomId> roomOf(ParticipantId participant) {
        return published.spaces().get(participant) instanceof AudienceSpace.Room room
                ? Optional.of(room.room())
                : Optional.empty();
    }

    @Override
    public Optional<AudienceSpace> spaceOf(ParticipantId participant) {
        return Optional.ofNullable(published.spaces().get(participant));
    }

    @Override
    public Set<ParticipantId> members(AudienceSpace space) {
        return published.members().getOrDefault(space, Set.of());
    }

    @Override
    public FloorId hallFloor() {
        return hallFloor;
    }

    @Override
    public Set<ConnectionId> connections(AudienceSpace space) {
        return published.connections().getOrDefault(space, Set.of());
    }

    private void tell(AudienceSpace space, boolean occupied) {
        for (OccupancyFeed.OccupancyListener listener : listeners) {
            try {
                occupancyEvents.execute(() -> {
                    try {
                        listener.occupancyChanged(space, occupied);
                    } catch (RuntimeException e) {
                        LOG.log(System.Logger.Level.WARNING, "Occupancy listener failed for " + space, e);
                    }
                });
            } catch (RejectedExecutionException e) {
                LOG.log(System.Logger.Level.DEBUG, "World stopped; dropped an occupancy change of " + space);
            }
        }
    }

    private static <T> Map<AudienceSpace, Set<T>> freeze(Map<AudienceSpace, Set<T>> map) {
        Map<AudienceSpace, Set<T>> frozen = new HashMap<>();
        map.forEach((space, values) -> frozen.put(space, Set.copyOf(values)));
        return Map.copyOf(frozen);
    }

    /** One published, immutable copy. */
    private record Copy(
            Map<ParticipantId, AudienceSpace> spaces,
            Map<AudienceSpace, Set<ParticipantId>> members,
            Map<AudienceSpace, Set<ConnectionId>> connections) {

        static final Copy EMPTY = new Copy(Map.of(), Map.of(), Map.of());
    }
}
