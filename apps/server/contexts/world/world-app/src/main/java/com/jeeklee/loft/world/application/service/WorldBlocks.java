package com.jeeklee.loft.world.application.service;

import com.jeeklee.loft.world.application.dto.WorldCommand;
import com.jeeklee.loft.world.domain.model.common.ParticipantId;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * Social's blocks → the world actor (Rulings R4, R8; M3 V5). The actor holds blocks directed, as social stores
 * them, and judges a pair blocked when either side blocked.
 *
 * <ul>
 *   <li><b>At join</b> ({@link WorldSessionService}): whom the joiner blocked is read here, on the socket's thread (a
 *       database read, never on the actor), and carried inside the {@code Join}, so the join never runs with a stale
 *       empty set (the first bubble the joiner could get is already filtered) and nothing the actor does in between
 *       (a grace expiry) can erase them (review V5 I1). Blocks of the
 *       joiner made by others are held for those others (from their own join and the events below); someone who is not
 *       in the world needs none.
 *   <li><b>Changes</b>: Committed block/unblock events after commit → {@code AddBlock}/{@code RemoveBlock}.
 *   <li><b>A change racing a join</b>: the {@code Join} replaces the blocker's whole set, so an {@code AddBlock} that
 *       reaches the actor before a {@code Join} carrying an older read would be lost (the actor also ignores an {@code
 *       AddBlock} from someone not in the world yet). Each event bumps its blocker's generation before telling the
 *       actor; a read remembers the generation it saw, and after the {@code Join} is told the join reads again and
 *       sends {@code SetBlocks} if it moved. Per read, not per user, so two tabs joining at once each check their own
 *       read (review V5 Minor 3).
 * </ul>
 */
@Service
@RequiredArgsConstructor
public class WorldBlocks {

    /** Whom a user blocks (social, one direction). May throw if the store is unreachable. */
    @FunctionalInterface
    public interface Source {
        Set<ParticipantId> blockedBy(ParticipantId blocker);
    }

    private final com.jeeklee.loft.world.application.port.WorldExecution worldExecution;
    private final Source source;
    /**
     * Per blocker, how many block events there were (only ever grows; one entry per person who ever blocked or unblocked
     * while the server ran, so bounded by the accounts).
     */
    private final Map<ParticipantId, Long> generations = new ConcurrentHashMap<>();

    /** Whom {@code user} blocks, read for a join, with the generation seen before the read. May throw. */
    public Read read(ParticipantId user) {
        long generation = generation(user);
        return new Read(source.blockedBy(user), generation);
    }

    /**
     * After the {@code Join} carrying {@code read} was told: re-reads and sends the blocks if an event came after that
     * read (it may have reached the actor before the Join and been replaced). May throw.
     */
    public void afterJoin(ParticipantId user, Read read) {
        long now = generation(user);
        if (now != read.generation()) {
            worldExecution.tell(new WorldCommand.SetBlocks(user, source.blockedBy(user)));
        }
    }

    private long generation(ParticipantId user) {
        return generations.getOrDefault(user, 0L);
    }

    private void changed(ParticipantId blocker) {
        generations.merge(blocker, 1L, Long::sum);
    }

    /** One join's read: whom the joiner blocked, and the joiner's generation before reading. */
    public record Read(Set<ParticipantId> blocked, long generation) {
        public Read {
            blocked = Set.copyOf(blocked);
        }
    }

    public void blocked(String blockerId, String blockedId) {
        ParticipantId blocker = new ParticipantId(blockerId);
        changed(blocker);
        worldExecution.tell(new WorldCommand.AddBlock(blocker, new ParticipantId(blockedId)));
    }

    public void unblocked(String blockerId, String blockedId) {
        ParticipantId blocker = new ParticipantId(blockerId);
        changed(blocker);
        worldExecution.tell(new WorldCommand.RemoveBlock(blocker, new ParticipantId(blockedId)));
    }
}
