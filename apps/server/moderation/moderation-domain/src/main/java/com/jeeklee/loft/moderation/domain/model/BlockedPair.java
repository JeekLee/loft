package com.jeeklee.loft.moderation.domain.model;

import com.jeeklee.loft.shared.annotation.CheckReturnValue;

/**
 * Two members kept apart by a block, whichever of them blocked (ruling R8: a block works both ways). Unordered:
 * {@code of(a, b).equals(of(b, a))}; {@link #first()} is the smaller id.
 */
@CheckReturnValue
public record BlockedPair(MemberId first, MemberId second) {

    public BlockedPair {
        if (first.value().compareTo(second.value()) >= 0) {
            throw new IllegalArgumentException("BlockedPair needs two distinct members, smaller id first");
        }
    }

    public static BlockedPair of(MemberId a, MemberId b) {
        int order = a.value().compareTo(b.value());
        if (order == 0) {
            throw new IllegalArgumentException("A member cannot be blocked from themselves");
        }
        return order < 0 ? new BlockedPair(a, b) : new BlockedPair(b, a);
    }

    /** The member on the other side from {@code member}, who must be one of the two. */
    public MemberId other(MemberId member) {
        if (member.equals(first)) {
            return second;
        }
        if (member.equals(second)) {
            return first;
        }
        throw new IllegalArgumentException(member + " is not in this pair");
    }
}
