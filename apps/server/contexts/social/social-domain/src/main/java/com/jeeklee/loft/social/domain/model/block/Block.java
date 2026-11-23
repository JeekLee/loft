package com.jeeklee.loft.social.domain.model.block;

import com.jeeklee.loft.shared.annotation.CheckReturnValue;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import com.jeeklee.loft.social.domain.exception.BlockErrorCode;
import com.jeeklee.loft.social.domain.model.common.UserId;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Objects;

/**
 * {@code blocker} blocked {@code blocked} (ruling R8). A block works both ways: neither hears nor sees the bubbles and
 * emotes of the other (enforced by the world, M3 V5); the avatar stays visible. Identity is the pair; adding the same
 * pair again is a no-op for the use case.
 */
@CheckReturnValue
public record Block(UserId blocker, UserId blocked, Instant createdAt) {

    /** How many people one member may block (plan "차단"). */
    public static final int MAX_PER_BLOCKER = 200;

    public Block {
        Objects.requireNonNull(blocker, "blocker");
        Objects.requireNonNull(blocked, "blocked");
        Objects.requireNonNull(createdAt, "createdAt");
    }

    /**
     * A new block.
     *
     * @param currentBlocks how many people {@code blocker} blocks now (the new one not counted)
     * @throws com.jeeklee.loft.shared.exception.BadRequestException {@code MOD-001} for a self-block
     * @throws com.jeeklee.loft.shared.exception.ConflictException {@code MOD-003} when the blocker already blocks
     *     {@value #MAX_PER_BLOCKER} people
     */
    public static Block of(UserId blocker, UserId blocked, int currentBlocks, Instant now) {
        if (blocker.equals(blocked)) {
            throw ExceptionCreator.create(BlockErrorCode.CANNOT_BLOCK_SELF);
        }
        if (currentBlocks >= MAX_PER_BLOCKER) {
            throw ExceptionCreator.create(BlockErrorCode.BLOCK_LIMIT_REACHED);
        }
        // timestamptz keeps microseconds; truncating here makes a stored block equal the one created.
        return new Block(blocker, blocked, now.truncatedTo(ChronoUnit.MICROS));
    }

    /** Rebuilds a stored block (persistence adapters only). */
    public static Block restore(UserId blocker, UserId blocked, Instant createdAt) {
        return new Block(blocker, blocked, createdAt);
    }

    public boolean involves(UserId member) {
        return blocker.equals(member) || blocked.equals(member);
    }
}
