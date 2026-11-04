package com.jeeklee.loft.world.domain.service;

import com.jeeklee.loft.world.domain.model.BlockedPairs;
import com.jeeklee.loft.world.domain.model.Hearer;
import com.jeeklee.loft.world.domain.model.HearingRange;
import com.jeeklee.loft.world.domain.model.ParticipantId;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Set;

/**
 * Who a listener can hear on their floor (spec §4.3, Rulings R1/R8). Pure: the caller passes only people on the
 * listener's floor (another floor is never heard) and the listener's previous audible set for the hysteresis.
 *
 * <ul>
 *   <li>never themselves, never someone in a blocked pair with them (either direction);
 *   <li>both in the same room: heard at any distance;
 *   <li>one in a room and the other not, or different rooms: never;
 *   <li>both in the open: heard within {@link HearingRange#enterPx()}, kept while within
 *       {@link HearingRange#leavePx()} if heard before. Distance is Euclidean between feet.
 * </ul>
 */
public final class HearingRule {

    private final HearingRange range;

    public HearingRule(HearingRange range) {
        this.range = range;
    }

    /** The new audible set of {@code listener} among {@code sameFloor} (the listener may be in it). */
    public Set<ParticipantId> audible(
            Hearer listener, Collection<Hearer> sameFloor, BlockedPairs blocked, Set<ParticipantId> previous) {
        Set<ParticipantId> out = new LinkedHashSet<>();
        for (Hearer speaker : sameFloor) {
            if (hears(listener, speaker, blocked, previous.contains(speaker.id()))) {
                out.add(speaker.id());
            }
        }
        return Set.copyOf(out);
    }

    /** Whether {@code listener} hears {@code speaker}; {@code heardBefore} selects the leave radius. */
    public boolean hears(Hearer listener, Hearer speaker, BlockedPairs blocked, boolean heardBefore) {
        if (listener.id().equals(speaker.id())
                || blocked.blocked(listener.id(), speaker.id())
                || blocked.blocked(speaker.id(), listener.id())) {
            return false;
        }
        if (listener.room() != null || speaker.room() != null) {
            return Objects.equals(listener.room(), speaker.room());
        }
        double limit = heardBefore ? range.leavePx() : range.enterPx();
        return listener.position().distanceTo(speaker.position()) <= limit;
    }

    public HearingRange range() {
        return range;
    }
}
