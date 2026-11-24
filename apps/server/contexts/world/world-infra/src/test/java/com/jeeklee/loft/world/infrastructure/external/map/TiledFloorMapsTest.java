package com.jeeklee.loft.world.infrastructure.external.map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.jeeklee.loft.world.application.dto.WorldMaps;
import com.jeeklee.loft.world.domain.model.floor.FloorId;
import com.jeeklee.loft.world.domain.model.floor.FloorInfo;
import org.junit.jupiter.api.Test;

class TiledFloorMapsTest {

    @Test
    void loads_every_design_and_fails_startup_when_one_is_missing() {
        WorldMaps maps = new TiledFloorMaps(TiledFloorMaps.class.getClassLoader()).load();
        for (String design : java.util.List.of("default", "listening", "recording", "vinyl", "live")) {
            assertThat(maps.studio(design).info().mapId())
                    .isEqualTo(design.equals("default") ? "studio" : "studio-" + design);
            assertThat(maps.studio(design).door("exit")).isPresent();
        }
        ClassLoader missing = new ClassLoader(TiledFloorMaps.class.getClassLoader()) {
            @Override
            public java.io.InputStream getResourceAsStream(String name) {
                return name.equals("maps/studio-vinyl.tmj") ? null : super.getResourceAsStream(name);
            }
        };
        assertThatThrownBy(() -> new TiledFloorMaps(missing).load())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("maps/studio-vinyl.tmj");
    }

    @Test
    void theWorldHasTheHallTheFloorTemplateAndTheStudio() {
        WorldMaps maps = new TiledFloorMaps(TiledFloorMaps.class.getClassLoader()).load();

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
