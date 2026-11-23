package com.jeeklee.loft.world.application.actor;

import com.jeeklee.loft.world.domain.model.common.WorldPoint;
import com.jeeklee.loft.world.domain.model.floor.Area;
import com.jeeklee.loft.world.domain.model.floor.FloorId;
import com.jeeklee.loft.world.domain.model.floor.FloorInfo;
import com.jeeklee.loft.world.domain.model.floor.FloorMap;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

class StagesTest {
    @Test
    void chooses_the_nearest_walkable_cell_with_deterministic_row_order_ties() {
        var map = new FloorMap(
                new FloorInfo(new FloorId("studio"), 0, "studio"),
                4,
                4,
                32,
                List.of(new Area(32, 32, 32, 32)),
                List.of(new WorldPoint(16, 16)),
                List.of(),
                List.of(),
                List.of(),
                0,
                List.of(new Area(32, 32, 64, 64)));
        assertThat(Stages.boothTarget(map)).contains(new WorldPoint(80, 48));
    }

    @Test
    void versions_are_monotonic_per_room_and_seeded_by_boot_time() {
        var stages = new Stages(1000);
        assertThat(stages.nextVersion("a")).isEqualTo(1000001);
        assertThat(stages.nextVersion("b")).isEqualTo(1000001);
        assertThat(stages.nextVersion("a")).isEqualTo(1000002);
        assertThat(new Stages(1001).nextVersion("a")).isGreaterThan(1000002);
    }
}
