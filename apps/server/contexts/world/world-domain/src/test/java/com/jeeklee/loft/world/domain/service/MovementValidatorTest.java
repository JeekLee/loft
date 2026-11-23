package com.jeeklee.loft.world.domain.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.world.domain.model.floor.FloorMap;
import com.jeeklee.loft.world.domain.model.TestFloorMaps;
import com.jeeklee.loft.world.domain.model.common.WorldPoint;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class MovementValidatorTest {

    private static final Instant T0 = Instant.parse("2026-11-04T12:00:00Z");
    private static final MoveBudget PLENTY = new MoveBudget(10_000, T0);

    private final FloorMap map = TestFloorMaps.hall();
    private final MovementValidator validator = new MovementValidator();

    private MoveVerdict check(int fx, int fy, int tx, int ty) {
        return validator.check(map, new WorldPoint(fx, fy), new WorldPoint(tx, ty), PLENTY, false);
    }

    @Test
    void theBudgetDecidesTheSpeed() {
        WorldPoint from = new WorldPoint(48, 48);
        assertThat(validator.check(map, from, new WorldPoint(48, 68), new MoveBudget(20, T0), false))
                .isEqualTo(MoveVerdict.ACCEPTED);
        assertThat(validator.check(map, from, new WorldPoint(48, 69), new MoveBudget(20, T0), false))
                .isEqualTo(MoveVerdict.TOO_FAST);
        assertThat(validator.check(map, from, new WorldPoint(300, 240), MoveBudget.empty(T0), false))
                .isEqualTo(MoveVerdict.TOO_FAST);
        assertThat(validator.check(map, from, from, MoveBudget.empty(T0), false))
                .isEqualTo(MoveVerdict.ACCEPTED);
    }

    @Test
    void acceptsOpenMovesIncludingDiagonal() {
        assertThat(check(48, 48, 48, 198)).isEqualTo(MoveVerdict.ACCEPTED);
        assertThat(check(48, 48, 140, 100)).isEqualTo(MoveVerdict.ACCEPTED);
    }

    @Test
    void rejectsABlockedTargetAndAPathThroughAWall() {
        assertThat(check(144, 48, 176, 48)).isEqualTo(MoveVerdict.BLOCKED);
        assertThat(check(150, 48, 200, 48)).isEqualTo(MoveVerdict.BLOCKED);
    }

    @Test
    void rejectsCrossingAThinWallBetweenTwoWalkableCells() {
        assertThat(check(240, 48, 272, 48)).isEqualTo(MoveVerdict.BLOCKED);
        assertThat(check(240, 112, 272, 112)).isEqualTo(MoveVerdict.ACCEPTED);
    }

    @Test
    void aDiagonalNeedsBothOrthogonalRoutesFree() {
        // Cells (9, 6) and (8, 7) are blocked and meet at (288, 224), a point in neither half-open rect.
        assertThat(check(272, 208, 304, 240)).isEqualTo(MoveVerdict.BLOCKED);
        // The exact diagonal through the grid corner (128, 128) next to the blocked cell (3, 4).
        assertThat(check(48, 48, 140, 140)).isEqualTo(MoveVerdict.BLOCKED);
        // A corner with all four cells walkable and no thin wall is fine.
        assertThat(check(16, 16, 48, 48)).isEqualTo(MoveVerdict.ACCEPTED);
        // The thin glass strip blocks the step (7,2)->(8,2): the diagonal (7,3)->(8,2) through (256,96) is refused.
        assertThat(check(240, 112, 272, 80)).isEqualTo(MoveVerdict.BLOCKED);
    }

    @Test
    void walksAlongAWallWithoutTouchingIt() {
        assertThat(check(192, 20, 192, 150)).isEqualTo(MoveVerdict.ACCEPTED);
    }

    @Test
    void standingUpLeavesTheSeatRectThroughTheSeatCellOnly() {
        WorldPoint seat = new WorldPoint(112, 144); // seat "7" on the solid block over cell (3, 4)
        assertThat(validator.check(map, seat, new WorldPoint(80, 144), PLENTY, true))
                .isEqualTo(MoveVerdict.ACCEPTED);
        // Without the seat exemption the same move is refused (nobody else may start inside a rect).
        assertThat(validator.check(map, seat, new WorldPoint(80, 144), PLENTY, false))
                .isEqualTo(MoveVerdict.BLOCKED);
    }

    @Test
    void standingUpCannotCrossFurnitureThatExtendsBeyondTheSeatCell() {
        // A counter rect spanning cells (2..4, 4) with the seat at its middle: leaving sideways exits the rect
        // outside the seat cell, so the far side of the counter is refused; leaving upward is fine.
        FloorMap counter = TestFloorMaps.withCounter();
        WorldPoint seat = new WorldPoint(112, 144);
        assertThat(validator.check(counter, seat, new WorldPoint(48, 144), PLENTY, true))
                .isEqualTo(MoveVerdict.BLOCKED);
        assertThat(validator.check(counter, seat, new WorldPoint(112, 112), PLENTY, true))
                .isEqualTo(MoveVerdict.ACCEPTED);
    }

    @Test
    void aTargetInsideARectIsRefusedEvenInAWalkableCell() {
        // The glass strip [248,256) x [0,96) lies in cell (7, 1), whose centre (240, 48) is outside it.
        assertThat(check(240, 48, 250, 48)).isEqualTo(MoveVerdict.BLOCKED);
    }

    @Test
    void rejectsOutOfBounds() {
        assertThat(check(10, 48, -1, 48)).isEqualTo(MoveVerdict.OUT_OF_BOUNDS);
        assertThat(check(300, 240, 320, 240)).isEqualTo(MoveVerdict.OUT_OF_BOUNDS);
        assertThat(check(300, 240, 300, 256)).isEqualTo(MoveVerdict.OUT_OF_BOUNDS);
    }

    @Test
    void aBoothIsClosedToWalking() {
        // A booth over cells (0..1, 3..4) of the test hall: walkable cells, but nobody may stand in them (M4).
        FloorMap booth = TestFloorMaps.withBooth(new com.jeeklee.loft.world.domain.model.floor.Area(0, 96, 64, 64));
        assertThat(validator.check(booth, new WorldPoint(48, 48), new WorldPoint(48, 112), PLENTY, false))
                .isEqualTo(MoveVerdict.BLOCKED);
        // Passing through the booth is refused too, and the cells around it stay open.
        assertThat(validator.check(booth, new WorldPoint(16, 80), new WorldPoint(16, 176), PLENTY, false))
                .isEqualTo(MoveVerdict.BLOCKED);
        assertThat(validator.check(booth, new WorldPoint(48, 48), new WorldPoint(80, 112), PLENTY, false))
                .isEqualTo(MoveVerdict.ACCEPTED);
        // The walk model (conformance) does not change: booth cells are not collision cells.
        assertThat(booth.isBlocked(new WorldPoint(48, 112))).isFalse();
        assertThat(booth.inBooth(new WorldPoint(48, 112))).isTrue();
    }
}
