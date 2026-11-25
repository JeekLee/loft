package com.jeeklee.loft.world.domain.model.hearing;

import com.jeeklee.loft.shared.annotation.CheckReturnValue;
import com.jeeklee.loft.world.domain.model.common.ParticipantId;
import lombok.NonNull;

/**
 * Two different people on a floor as an unordered pair (Ruling R18: hearing is decided per pair, so A hears B exactly
 * when B hears A). {@link #of} orders the two ids, so the pair is equal whichever way round it is named.
 *
 * @param first the smaller id (by its string form)
 * @param second the larger id
 */
@CheckReturnValue
public record HearingPair(
        @NonNull ParticipantId first, @NonNull ParticipantId second) {

    public HearingPair {
        if (first.value().compareTo(second.value()) >= 0) {
            throw new IllegalArgumentException("A hearing pair is two different people, smaller id first");
        }
    }

    public static HearingPair of(ParticipantId a, ParticipantId b) {
        return a.value().compareTo(b.value()) < 0 ? new HearingPair(a, b) : new HearingPair(b, a);
    }

    public boolean contains(ParticipantId id) {
        return first.equals(id) || second.equals(id);
    }

    /** The other one of the pair; {@code id} must be in it. */
    public ParticipantId other(ParticipantId id) {
        if (first.equals(id)) {
            return second;
        }
        if (second.equals(id)) {
            return first;
        }
        throw new IllegalArgumentException(id + " is not in " + this);
    }
}
