package com.jeeklee.loft.studio.domain.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.jeeklee.loft.studio.domain.model.studio.FloorNumber;
import com.jeeklee.loft.studio.domain.model.studio.FloorSlot;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class SlotAllocatorTest {

    private static final FloorNumber F2 = new FloorNumber(2);
    private static final FloorNumber F3 = new FloorNumber(3);

    @Test
    void emptyFloorTwoGivesSlotOne() {
        assertThat(SlotAllocator.lowestFree(List.of(F2), Set.of())).contains(FloorSlot.of(2, 1));
    }

    @Test
    void fillsFloorTwoInSlotOrder() {
        Set<FloorSlot> taken = new HashSet<>();
        for (int slot = 1; slot <= 4; slot++) {
            FloorSlot next = SlotAllocator.lowestFree(List.of(F2), taken).orElseThrow();
            assertThat(next).isEqualTo(FloorSlot.of(2, slot));
            taken.add(next);
        }
        // Floor two is full: no free slot, so the caller adds floor three.
        assertThat(SlotAllocator.lowestFree(List.of(F2), taken)).isEmpty();
        assertThat(SlotAllocator.nextFloor(List.of(F2))).isEqualTo(F3);
        assertThat(SlotAllocator.lowestFree(List.of(F2, F3), taken)).contains(FloorSlot.of(3, 1));
    }

    @Test
    void reusesAFreedSlotOnALowerFloorFirst() {
        Set<FloorSlot> taken = Set.of(FloorSlot.of(2, 1), FloorSlot.of(2, 3), FloorSlot.of(2, 4), FloorSlot.of(3, 1));
        assertThat(SlotAllocator.lowestFree(List.of(F3, F2), taken)).contains(FloorSlot.of(2, 2));
    }

    @Test
    void ignoresTheGroundFloorAndTakenSlotsElsewhere() {
        Set<FloorSlot> taken = Set.of(FloorSlot.of(1, 1), FloorSlot.of(1, 2));
        assertThat(SlotAllocator.lowestFree(List.of(F2), taken)).contains(FloorSlot.of(2, 1));
        assertThatThrownBy(() -> SlotAllocator.lowestFree(List.of(new FloorNumber(1)), Set.of()))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void nextFloorOfNoFloorsIsTwo() {
        assertThat(SlotAllocator.nextFloor(List.of())).isEqualTo(F2);
        assertThat(SlotAllocator.nextFloor(List.of(F3, F2))).isEqualTo(new FloorNumber(4));
    }
}
