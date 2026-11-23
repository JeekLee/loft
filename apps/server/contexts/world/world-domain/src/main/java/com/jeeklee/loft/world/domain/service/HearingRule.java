package com.jeeklee.loft.world.domain.service;

import com.jeeklee.loft.world.domain.model.common.ParticipantId;
import com.jeeklee.loft.world.domain.model.hearing.BlockedPairs;
import com.jeeklee.loft.world.domain.model.hearing.Hearer;
import com.jeeklee.loft.world.domain.model.hearing.HearingPair;
import com.jeeklee.loft.world.domain.model.hearing.HearingRange;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Who hears whom on a floor (spec §4.3, Rulings R1/R8/R18). Pure: the caller passes only people on one floor (another
 * floor is never heard) and the pairs that were connected at the last decision, for the hysteresis.
 *
 * <p>The relation is symmetric (R18): each unordered pair is decided once, and a listener's set is everyone they share
 * a connected pair with. Voice enforcement is the publisher's subscription permissions, so "who I hear" and "who may
 * hear me" are one set.
 *
 * <ul>
 *   <li>never oneself, never a blocked pair (a block either way);
 *   <li>both in the same room: connected at any distance;
 *   <li>one in a room and the other not, or different rooms: never;
 *   <li>both in the open: connected within {@link HearingRange#enterPx()}, kept while within
 *       {@link HearingRange#leavePx()} if the pair was connected. Distance is Euclidean between feet.
 * </ul>
 */
public final class HearingRule {

    private final HearingRange range;

    public HearingRule(HearingRange range) {
        this.range = range;
    }

    /** The connected pairs among {@code sameFloor}, given the pairs connected at the last decision. */
    public Set<HearingPair> pairs(Collection<Hearer> sameFloor, BlockedPairs blocked, Set<HearingPair> previous) {
        List<Hearer> people = List.copyOf(sameFloor);
        Set<HearingPair> out = new HashSet<>();
        for (int i = 0; i < people.size(); i++) {
            Hearer a = people.get(i);
            for (int j = i + 1; j < people.size(); j++) {
                Hearer b = people.get(j);
                if (a.id().equals(b.id())) {
                    continue;
                }
                HearingPair pair = HearingPair.of(a.id(), b.id());
                if (hears(a, b, blocked, previous.contains(pair))) {
                    out.add(pair);
                }
            }
        }
        return Set.copyOf(out);
    }

    /** Everyone {@code listener} shares a connected pair with: whom they hear, and who hears them. */
    public static Set<ParticipantId> audibleOf(ParticipantId listener, Set<HearingPair> pairs) {
        Set<ParticipantId> out = new HashSet<>();
        for (HearingPair pair : pairs) {
            if (pair.contains(listener)) {
                out.add(pair.other(listener));
            }
        }
        return Set.copyOf(out);
    }

    /**
     * Whether {@code a} and {@code b} hear each other; {@code connectedBefore} selects the leave radius. Symmetric in
     * {@code a} and {@code b}.
     */
    public boolean hears(Hearer a, Hearer b, BlockedPairs blocked, boolean connectedBefore) {
        if (a.id().equals(b.id()) || blocked.blocked(a.id(), b.id()) || blocked.blocked(b.id(), a.id())) {
            return false;
        }
        if (a.room() != null || b.room() != null) {
            return Objects.equals(a.room(), b.room());
        }
        double limit = connectedBefore ? range.leavePx() : range.enterPx();
        return a.position().distanceTo(b.position()) <= limit;
    }

    public HearingRange range() {
        return range;
    }
}
