package com.jeeklee.loft.world.domain.model.floor;

import com.jeeklee.loft.shared.annotation.CheckReturnValue;
import com.jeeklee.loft.world.domain.model.common.ParticipantId;
import com.jeeklee.loft.world.domain.model.presence.Presence;
import com.jeeklee.loft.world.domain.model.studio.StudioInfo;
import com.jeeklee.loft.world.domain.model.studio.StudioNeon;
import com.jeeklee.loft.world.domain.model.studio.StudioSlot;
import java.util.List;
import lombok.NonNull;
import org.jspecify.annotations.Nullable;

/**
 * Full state of one floor, or of one studio room, for one receiver. {@code seq} is the floor's (room's) broadcast seq
 * when it was taken: the receiver applies only events of that scope with a greater seq. Never contains speech bubbles
 * or emotes. A floor snapshot carries the floor's studio doors in {@code slots} (empty for floor 1) and no
 * {@code studio}; a room snapshot carries its {@code studio} (its {@code floor.mapId()} is {@code studio}) and no
 * slots.
 */
@CheckReturnValue
public record FloorSnapshot(
        long seq,
        @NonNull ParticipantId self,
        @NonNull FloorInfo floor,
        @NonNull List<Presence> presences,
        @NonNull List<StudioSlot> slots,
        @Nullable StudioInfo studio,
        @NonNull List<StudioNeon> neons) {

    public FloorSnapshot {
        presences = List.copyOf(presences);
        slots = List.copyOf(slots);
        neons = List.copyOf(neons);
    }

    public FloorSnapshot(
            long seq,
            ParticipantId self,
            FloorInfo floor,
            List<Presence> presences,
            List<StudioSlot> slots,
            @Nullable StudioInfo studio) {
        this(seq, self, floor, presences, slots, studio, List.of());
    }

    /** A floor snapshot without studio doors. */
    public FloorSnapshot(long seq, ParticipantId self, FloorInfo floor, List<Presence> presences) {
        this(seq, self, floor, presences, List.of(), null);
    }
}
