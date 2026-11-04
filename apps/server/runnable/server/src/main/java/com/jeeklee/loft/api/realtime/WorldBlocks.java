package com.jeeklee.loft.api.realtime;

import com.jeeklee.loft.moderation.application.event.UserBlocked;
import com.jeeklee.loft.moderation.application.event.UserUnblocked;
import com.jeeklee.loft.moderation.application.service.BlockService;
import com.jeeklee.loft.moderation.domain.model.MemberId;
import com.jeeklee.loft.world.application.command.WorldCommand;
import com.jeeklee.loft.world.domain.model.ParticipantId;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Moderation's blocks → the world actor (Rulings R4, R8; M3 V5). The actor holds blocks directed, as moderation stores
 * them, and judges a pair blocked when either side blocked.
 *
 * <ul>
 *   <li><b>At join</b> ({@link WorldGateway}): whom the joiner blocked is read here, on the socket's thread (a
 *       database read, never on the actor), and told as {@code SetBlocks} right before the {@code Join}, so the join
 *       never runs with a stale empty set: the first bubble the joiner could get is already filtered. Blocks of the
 *       joiner made by others are held for those others (from their own join and the events below); someone who is not
 *       in the world needs none.
 *   <li><b>Changes</b>: {@link UserBlocked}/{@link UserUnblocked} after commit → {@code AddBlock}/{@code RemoveBlock}.
 *   <li><b>A change racing a join</b>: the join's {@code SetBlocks} replaces the blocker's whole set, so an {@code
 *       AddBlock} told between the join's read and its {@code SetBlocks} would be lost. Each event marks its blocker
 *       before telling the actor; the join clears the mark before reading and, after telling {@code SetBlocks} and
 *       {@code Join}, reads again if the mark came back (the same pattern as the profile in {@link WorldGateway}).
 * </ul>
 */
@Component
public class WorldBlocks {

    /** Whom a user blocks (moderation, one direction). May throw if the store is unreachable. */
    @FunctionalInterface
    public interface Source {
        Set<ParticipantId> blockedBy(ParticipantId blocker);
    }

    private final WorldRuntime world;
    private final Source source;
    /** Blockers whose blocks changed since a join read them. */
    private final Set<ParticipantId> changed = ConcurrentHashMap.newKeySet();

    @Autowired
    public WorldBlocks(WorldRuntime world, BlockService blocks) {
        this(
                world,
                blocker -> blocks.blockedIdsOf(new MemberId(blocker.value())).stream()
                        .map(id -> new ParticipantId(id.value()))
                        .collect(Collectors.toUnmodifiableSet()));
    }

    /** Without moderation (tests). */
    public WorldBlocks(WorldRuntime world, Source source) {
        this.world = world;
        this.source = source;
    }

    /** Whom {@code user} blocks, read for a join; starts watching for a change racing that join. */
    WorldCommand.SetBlocks read(ParticipantId user) {
        changed.remove(user);
        return new WorldCommand.SetBlocks(user, source.blockedBy(user));
    }

    /** After the join's {@code SetBlocks} and {@code Join} were told: re-sends the blocks if they changed meanwhile. */
    void afterJoin(ParticipantId user) {
        if (changed.remove(user)) {
            world.tell(new WorldCommand.SetBlocks(user, source.blockedBy(user)));
        }
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onUserBlocked(UserBlocked event) {
        ParticipantId blocker = new ParticipantId(event.blocker().value());
        changed.add(blocker);
        world.tell(new WorldCommand.AddBlock(
                blocker, new ParticipantId(event.blocked().value())));
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onUserUnblocked(UserUnblocked event) {
        ParticipantId blocker = new ParticipantId(event.blocker().value());
        changed.add(blocker);
        world.tell(new WorldCommand.RemoveBlock(
                blocker, new ParticipantId(event.blocked().value())));
    }
}
