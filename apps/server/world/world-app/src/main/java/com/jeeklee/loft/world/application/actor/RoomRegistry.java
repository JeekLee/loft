package com.jeeklee.loft.world.application.actor;

import com.jeeklee.loft.world.application.port.RoomId;
import com.jeeklee.loft.world.application.port.RoomMembership;
import com.jeeklee.loft.world.domain.model.ParticipantId;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/**
 * What outlives a studio room inside the world actor (M4): the last seq of every room that emptied, so a reopened room
 * keeps counting from there. Ruling R25: room seqs are monotonic per studio id for the life of the process, so a seq
 * is never forgotten, not even when the studio closes (public studio ids come back; one long per studio ever opened).
 * It also holds the published room membership.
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

    void publish(Map<ParticipantId, RoomId> membership) {
        published = Map.copyOf(membership);
    }

    @Override
    public Optional<RoomId> roomOf(ParticipantId participant) {
        return Optional.ofNullable(published.get(participant));
    }
}
