package com.jeeklee.loft.world.infrastructure.map;

import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.world.application.port.WorldMaps;
import com.jeeklee.loft.world.domain.model.FloorId;
import com.jeeklee.loft.world.domain.model.FloorInfo;
import org.junit.jupiter.api.Test;

class TiledFloorMapsTest {

    @Test
    void theWorldHasTheHallTheFloorTemplateAndTheStudio() {
        WorldMaps maps = new TiledFloorMaps().load();

        // R2: floor "1" = hall-1f; floors 2 and up are instances of floor-template (the actor relabels them).
        assertThat(maps.hall().info()).isEqualTo(new FloorInfo(new FloorId("1"), 1, "hall-1f"));
        // M4 S5: the template is no floor of its own; floors 2 and up come from the studio directory.
        assertThat(maps.floorTemplate().info())
                .isEqualTo(new FloorInfo(new FloorId("floor-template"), 0, "floor-template"));
        assertThat(maps.floorTemplate().studioSlots()).isEqualTo(4);
        assertThat(maps.studio().info().mapId()).isEqualTo("studio");
        assertThat(maps.studio().door("exit")).isPresent();
    }
}
