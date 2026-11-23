package com.jeeklee.loft.world.application.actor;

import com.jeeklee.loft.world.domain.model.common.WorldPoint;
import com.jeeklee.loft.world.domain.model.floor.Area;
import com.jeeklee.loft.world.domain.model.floor.Cell;
import com.jeeklee.loft.world.domain.model.floor.FloorMap;
import com.jeeklee.loft.world.domain.model.stage.Stage;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/** Actor-confined stage storage and room versions, retained when a room empties. */
final class Stages {
    private final Map<String, Stage> active = new HashMap<>();
    private final Map<String, Long> versions = new HashMap<>();
    private final long bootVersion;

    Stages(long bootMs) {
        bootVersion = bootMs * 1000;
    }

    @Nullable
    Stage get(String room) {
        return active.get(room);
    }

    void put(String room, Stage stage) {
        active.put(room, stage);
    }

    @Nullable
    Stage remove(String room) {
        return active.remove(room);
    }

    long nextVersion(String room) {
        return versions.merge(room, bootVersion + 1, (last, initial) -> last + 1);
    }

    static Optional<WorldPoint> boothTarget(FloorMap map) {
        WorldPoint best = null;
        double distance = Double.POSITIVE_INFINITY;
        for (Area booth : map.booths()) {
            double cx = booth.x() + booth.width() / 2.0, cy = booth.y() + booth.height() / 2.0;
            for (int row = 0; row < map.rows(); row++)
                for (int col = 0; col < map.columns(); col++) {
                    Cell cell = new Cell(col, row);
                    WorldPoint point = map.centreOf(cell);
                    double d = Math.hypot(point.x() - cx, point.y() - cy);
                    if (booth.contains(point) && !map.isBlocked(cell) && d < distance) {
                        best = point;
                        distance = d;
                    }
                }
        }
        return Optional.ofNullable(best);
    }
}
