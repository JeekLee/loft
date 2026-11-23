package com.jeeklee.loft.world.domain.model;

import com.jeeklee.loft.world.domain.model.common.Facing;
import com.jeeklee.loft.world.domain.model.common.Seat;
import com.jeeklee.loft.world.domain.model.common.WorldPoint;
import com.jeeklee.loft.world.domain.model.floor.Area;
import com.jeeklee.loft.world.domain.model.floor.Cell;
import com.jeeklee.loft.world.domain.model.floor.Door;
import com.jeeklee.loft.world.domain.model.floor.FloorId;
import com.jeeklee.loft.world.domain.model.floor.FloorInfo;
import com.jeeklee.loft.world.domain.model.floor.FloorMap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import org.junit.jupiter.api.Test;

class FloorMapTest {

    private final FloorMap map = TestFloorMaps.hall();

    @Test
    void boundsArePixelsOfTheGrid() {
        assertThat(map.widthPx()).isEqualTo(320);
        assertThat(map.heightPx()).isEqualTo(256);
        assertThat(map.contains(new WorldPoint(0, 0))).isTrue();
        assertThat(map.contains(new WorldPoint(319, 255))).isTrue();
        assertThat(map.contains(new WorldPoint(320, 10))).isFalse();
        assertThat(map.contains(new WorldPoint(10, -1))).isFalse();
    }

    @Test
    void aCellIsBlockedIffItsCentreIsInACollisionRect() {
        assertThat(map.cellOf(new WorldPoint(176, 40))).isEqualTo(new Cell(5, 1));
        assertThat(map.isBlocked(new WorldPoint(176, 40))).isTrue();
        assertThat(map.isBlocked(new WorldPoint(176, 240))).isFalse();
        assertThat(map.isBlocked(new WorldPoint(48, 48))).isFalse();
        // The glass strip covers neither centre (240 / 272): both cells stay walkable.
        assertThat(map.isBlocked(new Cell(7, 0))).isFalse();
        assertThat(map.isBlocked(new Cell(8, 0))).isFalse();
        assertThat(map.isBlocked(new Cell(-1, 0))).isTrue();
        assertThat(map.isBlocked(new Cell(10, 0))).isTrue();
    }

    @Test
    void aStepIsBlockedIffTheCentreSegmentHitsARect() {
        assertThat(map.isStepBlocked(new Cell(7, 0), new Cell(8, 0))).isTrue();
        assertThat(map.isStepBlocked(new Cell(7, 3), new Cell(8, 3))).isFalse();
        assertThat(map.isStepBlocked(new Cell(0, 0), new Cell(1, 0))).isFalse();
    }

    @Test
    void halfOpenRectsIncludeTheLeftAndTopEdgeOnly() {
        Area rect = new Area(10, 10, 5, 5);
        assertThat(rect.contains(10, 10)).isTrue();
        assertThat(rect.contains(15, 12)).isFalse();
        assertThat(rect.contains(12, 15)).isFalse();
        // A segment along the right edge does not touch the region, along the left edge it does.
        assertThat(rect.intersects(new WorldPoint(15, 0), new WorldPoint(15, 30)))
                .isFalse();
        assertThat(rect.intersects(new WorldPoint(10, 0), new WorldPoint(10, 30)))
                .isTrue();
        assertThat(rect.intersects(new WorldPoint(0, 0), new WorldPoint(30, 30)))
                .isTrue();
        assertThat(rect.intersects(new WorldPoint(0, 20), new WorldPoint(30, 20)))
                .isFalse();
    }

    @Test
    void elevatorReachIncludesTheMargin() {
        assertThat(map.nearElevator(new WorldPoint(10, 200), 32)).isTrue();
        assertThat(map.nearElevator(new WorldPoint(90, 170), 32)).isTrue();
        assertThat(map.nearElevator(new WorldPoint(100, 200), 32)).isFalse();
        assertThat(map.nearElevator(new WorldPoint(48, 48), 32)).isFalse();
    }

    @Test
    void seatsAreFoundById() {
        assertThat(map.seat("7")).map(Seat::facing).contains(Facing.UP);
        assertThat(map.seat("nope")).isEmpty();
    }

    @Test
    void rejectsAMapWithoutSpawnsOrWithDuplicateSeats() {
        FloorInfo info = new FloorInfo(new FloorId("9"), 9, "x");
        assertThatThrownBy(() -> new FloorMap(info, 2, 2, 32, List.of(), List.of(), List.of(), List.of(), List.of(), 0))
                .isInstanceOf(IllegalArgumentException.class);
        Seat seat = new Seat("s", new WorldPoint(1, 1), Facing.DOWN, null);
        assertThatThrownBy(() -> new FloorMap(
                        info,
                        2,
                        2,
                        32,
                        List.of(),
                        List.of(new WorldPoint(1, 1)),
                        List.of(seat, seat),
                        List.of(),
                        List.of(),
                        0))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void findsDoorsByTargetWithTheirRectAndSlot() {
        Door door = map.door("studio:1").orElseThrow();
        assertThat(door.area()).isEqualTo(new Area(64, 0, 32, 32));
        assertThat(door.slot()).isEqualTo(1);
        assertThat(map.door("studio:9")).isEmpty();
    }

    @Test
    void aDoorCellIsTheCentreCellOfItsRect() {
        assertThat(map.door("studio:1").orElseThrow().centreCell(32)).isEqualTo(new WorldPoint(80, 16));
        assertThat(new Door("d", "x", new Area(96, 96, 64, 32), null).centreCell(32))
                .isEqualTo(new WorldPoint(144, 112));
    }

    @Test
    void withInfoRelabelsTheSameGeometry() {
        FloorMap three = map.withInfo(new FloorInfo(new FloorId("3"), 3, "floor-template"));
        assertThat(three.id()).isEqualTo(new FloorId("3"));
        assertThat(three.collisions()).isEqualTo(map.collisions());
        assertThat(three.doors()).isEqualTo(map.doors());
        assertThat(three.booths()).isEqualTo(map.booths());
    }
}
