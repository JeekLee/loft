package com.jeeklee.loft.world.application.actor;

import com.jeeklee.loft.world.domain.model.floor.FloorId;
import com.jeeklee.loft.world.domain.model.studio.StudioEntry;
import com.jeeklee.loft.world.domain.model.studio.StudioKind;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/**
 * The world actor's copy of the studio directory (M4): every studio by id, and the allocated ones by their door
 * (floor, slot) as well. Plain state, touched only on the actor's mailbox. It keeps the two maps consistent: one
 * studio per allocated slot.
 */
final class StudioDirectoryState {

    private final Map<String, StudioEntry> byId = new LinkedHashMap<>();
    private final Map<FloorId, Map<Integer, String>> allocatedBySlot = new HashMap<>();

    @Nullable
    StudioEntry get(String studioId) {
        return byId.get(studioId);
    }

    /** The allocated studio behind door {@code slot} of {@code floor}. */
    Optional<StudioEntry> allocatedAt(FloorId floor, int slot) {
        Map<Integer, String> slots = allocatedBySlot.get(floor);
        String id = slots == null ? null : slots.get(slot);
        return id == null ? Optional.empty() : Optional.ofNullable(byId.get(id));
    }

    /**
     * Adds or replaces the studio; returns the previous entry under the same id. The caller has already closed any
     * other studio holding the same allocated slot.
     */
    @Nullable
    StudioEntry put(StudioEntry entry) {
        StudioEntry previous = byId.put(entry.studioId(), entry);
        if (previous != null) {
            unindex(previous);
        }
        if (entry.info().kind() == StudioKind.ALLOCATED) {
            allocatedBySlot
                    .computeIfAbsent(entry.info().floor(), f -> new HashMap<>())
                    .put(entry.info().slot(), entry.studioId());
        }
        return previous;
    }

    @Nullable
    StudioEntry remove(String studioId) {
        StudioEntry removed = byId.remove(studioId);
        if (removed != null) {
            unindex(removed);
        }
        return removed;
    }

    List<String> ids() {
        return List.copyOf(byId.keySet());
    }

    private void unindex(StudioEntry entry) {
        Map<Integer, String> slots = allocatedBySlot.get(entry.info().floor());
        if (slots != null) {
            slots.remove(entry.info().slot(), entry.studioId());
        }
    }
}
