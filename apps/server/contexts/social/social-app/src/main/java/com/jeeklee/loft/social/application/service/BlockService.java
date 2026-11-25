package com.jeeklee.loft.social.application.service;

import com.jeeklee.loft.shared.exception.ExceptionCreator;
import com.jeeklee.loft.shared.lock.AdvisoryLock;
import com.jeeklee.loft.shared.lock.LockNamespace;
import com.jeeklee.loft.social.application.dao.BlockDao;
import com.jeeklee.loft.social.application.dto.BlockedMember;
import com.jeeklee.loft.social.application.event.UserBlocked;
import com.jeeklee.loft.social.application.event.UserUnblocked;
import com.jeeklee.loft.social.application.port.SocialMembers;
import com.jeeklee.loft.social.application.port.SocialMembers.Nickname;
import com.jeeklee.loft.social.application.repository.BlockRepository;
import com.jeeklee.loft.social.domain.exception.BlockErrorCode;
import com.jeeklee.loft.social.domain.model.block.Block;
import com.jeeklee.loft.social.domain.model.common.UserId;
import java.time.Clock;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Blocking (rulings R6, R8): add and remove are idempotent, a member blocks at most {@value Block#MAX_PER_BLOCKER}
 * people, a real change publishes {@link UserBlocked}/{@link UserUnblocked} (consumed after commit).
 */
@Service
@RequiredArgsConstructor
public class BlockService {

    @Transactional
    @AdvisoryLock(namespace = LockNamespace.BLOCK, key = "#blocker.toLowerCase()")
    public void blockForCaller(String blocker, String blocked) {
        block(BlockUserIds.viewer(blocker), BlockUserIds.parse(blocked));
    }

    @Transactional
    @AdvisoryLock(namespace = LockNamespace.BLOCK, key = "#blocker.toLowerCase()")
    public void unblockForCaller(String blocker, String blocked) {
        unblock(BlockUserIds.viewer(blocker), BlockUserIds.parse(blocked));
    }

    @Transactional(readOnly = true)
    public List<BlockedMember> blockedByForCaller(String blocker) {
        return blockedBy(BlockUserIds.viewer(blocker));
    }

    private final BlockRepository blockRepository;
    private final BlockDao blockDao;
    private final SocialMembers socialMembers;
    private final ApplicationEventPublisher applicationEventPublisher;
    private final Clock clock;
    private final SocialService socialService;

    /**
     * {@code blocker} blocks {@code blocked}. Blocking someone already blocked changes nothing (no event, no cap
     * check).
     *
     * @throws com.jeeklee.loft.shared.exception.BadRequestException {@code MOD-001} self-block
     * @throws com.jeeklee.loft.shared.exception.NotFoundException {@code MOD-002} unknown or deleted target
     * @throws com.jeeklee.loft.shared.exception.ConflictException {@code MOD-003} already blocking 200 people
     */
    @Transactional
    @AdvisoryLock(namespace = LockNamespace.BLOCK, key = "#blocker.value()")
    public void block(UserId blocker, UserId blocked) {
        requireOther(blocker, blocked);
        // Not coordinated with account deletion: if the target is deleted (and its blocks forgotten) between this check
        // and the insert, the row names a dead id. Harmless (ids are never reused, DELETE still removes it); accepted.
        if (socialMembers.account(blocked).isEmpty()) {
            throw ExceptionCreator.create(BlockErrorCode.USER_NOT_FOUND);
        }
        if (blockRepository.exists(blocker, blocked)) {
            return;
        }
        blockRepository.add(Block.of(blocker, blocked, blockRepository.countByBlocker(blocker), clock.instant()));
        socialService.blocked(blocker, blocked);
        applicationEventPublisher.publishEvent(new UserBlocked(blocker, blocked));
    }

    /**
     * {@code blocker} stops blocking {@code blocked}. No block (or an unknown target) changes nothing.
     *
     * @throws com.jeeklee.loft.shared.exception.BadRequestException {@code MOD-001} self
     */
    @Transactional
    @AdvisoryLock(namespace = LockNamespace.BLOCK, key = "#blocker.value()")
    public void unblock(UserId blocker, UserId blocked) {
        requireOther(blocker, blocked);
        if (blockRepository.remove(blocker, blocked)) {
            applicationEventPublisher.publishEvent(new UserUnblocked(blocker, blocked));
        }
    }

    /** The people {@code blocker} blocks, newest first, with their current nickname (null once deleted). */
    @Transactional(readOnly = true)
    public List<BlockedMember> blockedBy(UserId blocker) {
        List<Block> list = blockDao.blocksBy(blocker);
        Map<UserId, Nickname> found =
                socialMembers.nicknames(list.stream().map(Block::blocked).toList());
        return list.stream()
                .map(block -> new BlockedMember(
                        block.blocked().toString(),
                        found.containsKey(block.blocked()) ? found.get(block.blocked()) : null,
                        block.createdAt()))
                .toList();
    }

    /**
     * Whom {@code blocker} blocks, ids only (one direction, no nickname lookup). Loaded by the world when {@code
     * blocker} joins (M3 V5): the world holds blocks directed, so an unblock by one side of a mutual block keeps the
     * pair apart; the other direction is held for whoever made it, from their own join and the block events.
     */
    @Transactional(readOnly = true)
    public Set<UserId> blockedIdsOf(UserId blocker) {
        Set<UserId> ids = new LinkedHashSet<>();
        for (Block block : blockDao.blocksBy(blocker)) {
            ids.add(block.blocked());
        }
        return Set.copyOf(ids);
    }

    /**
     * Drops every block {@code member} made or received, after their account is deleted. Its own transaction: it runs
     * from an after-commit listener, where the deleting transaction is already over.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public int forget(UserId member) {
        return blockRepository.removeAllInvolving(member);
    }

    private static void requireOther(UserId blocker, UserId blocked) {
        if (blocker.equals(blocked)) {
            throw ExceptionCreator.create(BlockErrorCode.CANNOT_BLOCK_SELF);
        }
    }
}
