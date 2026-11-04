package com.jeeklee.loft.world.infrastructure.map;

import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.world.domain.model.FloorMap;
import java.util.List;
import org.junit.jupiter.api.Test;

class TiledFloorMapsTest {

    @Test
    void theWorldHasTheHallAsFloorOneAndTheTemplateAsFloorTwo() {
        List<FloorMap> floors = new TiledFloorMaps().load();

        // R2: world "loft", floor "1" = hall-1f, floor "2" = floor-template (the test 2F, until M4 creates floors)
        assertThat(floors)
                .extracting(
                        m -> m.id().value(),
                        m -> m.info().number(),
                        m -> m.info().mapId())
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("1", 1, "hall-1f"),
                        org.assertj.core.groups.Tuple.tuple("2", 2, "floor-template"));
    }
}
