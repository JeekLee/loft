package com.jeeklee.loft.moderation.domain.model;

import com.jeeklee.loft.moderation.domain.exception.ModerationErrorCode;
import com.jeeklee.loft.shared.annotation.CheckReturnValue;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Objects;

/**
 * {@code blocker} blocked {@code blocked} (ruling R8). A block works both ways: neither hears nor sees the bubbles and
 * emotes of the other (enforced by the world, M3 V5); the avatar stays visible. Identity is the pair; adding the same
 * pair again is a no-op for the use case.
 */
@CheckReturnValue
public record Block(MemberId blocker, MemberId blocked, Instant createdAt) {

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
    public static Block of(MemberId blocker, MemberId blocked, int currentBlocks, Instant now) {
        if (blocker.equals(blocked)) {
            throw ExceptionCreator.create(ModerationErrorCode.CANNOT_BLOCK_SELF);
        }
        if (currentBlocks >= MAX_PER_BLOCKER) {
            throw ExceptionCreator.create(ModerationErrorCode.BLOCK_LIMIT_REACHED);
        }
        // timestamptz keeps microseconds; truncating here makes a stored block equal the one created.
        return new Block(blocker, blocked, now.truncatedTo(ChronoUnit.MICROS));
    }

    /** Rebuilds a stored block (persistence adapters only). */
    public static Block restore(MemberId blocker, MemberId blocked, Instant createdAt) {
        return new Block(blocker, blocked, createdAt);
    }

    public boolean involves(MemberId member) {
        return blocker.equals(member) || blocked.equals(member);
    }

    /** The unordered pair: what the world needs (a block silences both directions). */
    public BlockedPair pair() {
        return BlockedPair.of(blocker, blocked);
    }
}
