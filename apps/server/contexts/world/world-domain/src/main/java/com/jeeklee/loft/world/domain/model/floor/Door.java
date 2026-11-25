package com.jeeklee.loft.world.domain.model.floor;

import com.jeeklee.loft.shared.annotation.CheckReturnValue;
import com.jeeklee.loft.world.domain.model.common.WorldPoint;
import lombok.NonNull;
import org.jspecify.annotations.Nullable;

/**
 * A map {@code door} object: {@code target} names where it leads ({@code elevator}, {@code studio:n} on an allocated
 * floor, {@code public-studio:n} in the hall, {@code exit} in a studio), {@code area} is its approach rectangle in
 * world pixels and {@code slot} the studio slot 1-4 on the floor template ({@code null} otherwise).
 */
@CheckReturnValue
public record Door(
        @NonNull String id,
        @NonNull String target,
        @NonNull Area area,
        @Nullable Integer slot) {

    /** True when {@code point} is inside the door rectangle grown by {@code reachPx} on every side. */
    public boolean reaches(WorldPoint point, int reachPx) {
        return area.containsWithin(point, reachPx);
    }

    /** The centre of the cell holding the rectangle's centre: where someone coming out of the door stands. */
    public WorldPoint centreCell(int tileSize) {
        int column = Math.floorDiv(area.x() + area.width() / 2, tileSize);
        int row = Math.floorDiv(area.y() + area.height() / 2, tileSize);
        return new WorldPoint(column * tileSize + tileSize / 2, row * tileSize + tileSize / 2);
    }
}
