package com.jeeklee.loft.world.application.actor;

import com.jeeklee.loft.world.application.port.RoomId;
import com.jeeklee.loft.world.application.port.RoomMembership;
import com.jeeklee.loft.world.domain.model.ParticipantId;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/**
 * What outlives a studio room inside the world actor (M4): the last seq of every room that emptied, so a reopened room
 * keeps counting from there (room seqs are monotonic per studio id), and the published room membership.
 *
 * <p>{@link RoomMembership} is read from other threads (voice, M3). The actor publishes an immutable copy after every
 * command that changed who is in which room, so readers never touch actor state and always see a whole map.
 */
final class RoomRegistry implements RoomMembership {

    /** Actor thread only. */
    private final Map<String, Long> lastSeqs = new HashMap<>();

    private volatile Map<ParticipantId, RoomId> published = Map.of();

    /** The seq a room reopening now starts from (0 for a studio never opened). */
    long seqOf(String studioId) {
        return lastSeqs.getOrDefault(studioId, 0L);
    }

    /** Called when a room empties and is dropped. */
    void remember(String studioId, long seq) {
        lastSeqs.put(studioId, seq);
    }

    /** A studio closed for good (its id is never allocated again): its seq need not be kept. */
    void forget(String studioId) {
        lastSeqs.remove(studioId);
    }

    void publish(Map<ParticipantId, RoomId> membership) {
        published = Map.copyOf(membership);
    }

    @Override
    public Optional<RoomId> roomOf(ParticipantId participant) {
        return Optional.ofNullable(published.get(participant));
    }
}
