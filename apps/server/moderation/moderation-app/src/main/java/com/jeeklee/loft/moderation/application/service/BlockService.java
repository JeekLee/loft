package com.jeeklee.loft.moderation.application.service;

import com.jeeklee.loft.moderation.application.dao.BlockDao;
import com.jeeklee.loft.moderation.application.event.UserBlocked;
import com.jeeklee.loft.moderation.application.event.UserUnblocked;
import com.jeeklee.loft.moderation.application.port.Member;
import com.jeeklee.loft.moderation.application.port.Members;
import com.jeeklee.loft.moderation.application.repository.BlockRepository;
import com.jeeklee.loft.moderation.domain.exception.ModerationErrorCode;
import com.jeeklee.loft.moderation.domain.model.Block;
import com.jeeklee.loft.moderation.domain.model.BlockedPair;
import com.jeeklee.loft.moderation.domain.model.MemberId;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import java.time.Clock;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Blocking (rulings R6, R8): add and remove are idempotent, a member blocks at most {@value Block#MAX_PER_BLOCKER}
 * people, a real change publishes {@link UserBlocked}/{@link UserUnblocked} (consumed after commit).
 */
@Service
public class BlockService {

    private final BlockRepository blocks;
    private final BlockDao blockReads;
    private final Members members;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    public BlockService(
            BlockRepository blocks,
            BlockDao blockReads,
            Members members,
            ApplicationEventPublisher events,
            Clock clock) {
        this.blocks = blocks;
        this.blockReads = blockReads;
        this.members = members;
        this.events = events;
        this.clock = clock;
    }

    /**
     * {@code blocker} blocks {@code blocked}. Blocking someone already blocked changes nothing (no event, no cap
     * check).
     *
     * @throws com.jeeklee.loft.shared.exception.BadRequestException {@code MOD-001} self-block
     * @throws com.jeeklee.loft.shared.exception.NotFoundException {@code MOD-002} unknown or deleted target
     * @throws com.jeeklee.loft.shared.exception.ConflictException {@code MOD-003} already blocking 200 people
     */
    @Transactional
    public void block(MemberId blocker, MemberId blocked) {
        requireOther(blocker, blocked);
        // Not coordinated with account deletion: if the target is deleted (and its blocks forgotten) between this check
        // and the insert, the row names a dead id. Harmless (ids are never reused, DELETE still removes it); accepted.
        if (members.find(blocked).isEmpty()) {
            throw ExceptionCreator.create(ModerationErrorCode.USER_NOT_FOUND);
        }
        blocks.lockBlocksOf(blocker);
        if (blocks.exists(blocker, blocked)) {
            return;
        }
        blocks.add(Block.of(blocker, blocked, blocks.countByBlocker(blocker), clock.instant()));
        events.publishEvent(new UserBlocked(blocker, blocked));
    }

    /**
     * {@code blocker} stops blocking {@code blocked}. No block (or an unknown target) changes nothing.
     *
     * @throws com.jeeklee.loft.shared.exception.BadRequestException {@code MOD-001} self
     */
    @Transactional
    public void unblock(MemberId blocker, MemberId blocked) {
        requireOther(blocker, blocked);
        blocks.lockBlocksOf(blocker);
        if (blocks.remove(blocker, blocked)) {
            events.publishEvent(new UserUnblocked(blocker, blocked));
        }
    }

    /** The people {@code blocker} blocks, newest first, with their current nickname (null once deleted). */
    @Transactional(readOnly = true)
    public List<BlockedMember> blockedBy(MemberId blocker) {
        List<Block> list = blockReads.blocksBy(blocker);
        Map<MemberId, Member> found =
                members.findAll(list.stream().map(Block::blocked).toList());
        return list.stream()
                .map(block -> new BlockedMember(
                        block.blocked(),
                        found.containsKey(block.blocked())
                                ? found.get(block.blocked()).nickname()
                                : null,
                        block.createdAt()))
                .toList();
    }

    /**
     * Whom {@code blocker} blocks, ids only (one direction, no nickname lookup). Loaded by the world when {@code
     * blocker} joins (M3 V5): the world holds blocks directed, so an unblock by one side of a mutual block keeps the
     * pair apart; the other direction is held for whoever made it, from their own join and the block events.
     */
    @Transactional(readOnly = true)
    public Set<MemberId> blockedIdsOf(MemberId blocker) {
        Set<MemberId> ids = new LinkedHashSet<>();
        for (Block block : blockReads.blocksBy(blocker)) {
            ids.add(block.blocked());
        }
        return Set.copyOf(ids);
    }

    /**
     * Every pair that keeps {@code member} apart from someone, whichever side blocked (ruling R8: both directions).
     * Loaded by the world when {@code member} joins (M3 V5).
     */
    @Transactional(readOnly = true)
    public Set<BlockedPair> pairsInvolving(MemberId member) {
        Set<BlockedPair> pairs = new LinkedHashSet<>();
        for (Block block : blockReads.blocksInvolving(member)) {
            pairs.add(block.pair());
        }
        return Set.copyOf(pairs);
    }

    /**
     * Drops every block {@code member} made or received, after their account is deleted. Its own transaction: it runs
     * from an after-commit listener, where the deleting transaction is already over.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public int forget(MemberId member) {
        return blocks.removeAllInvolving(member);
    }

    private static void requireOther(MemberId blocker, MemberId blocked) {
        if (blocker.equals(blocked)) {
            throw ExceptionCreator.create(ModerationErrorCode.CANNOT_BLOCK_SELF);
        }
    }
}
