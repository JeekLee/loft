package com.jeeklee.loft.world.domain.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.world.domain.model.FloorMap;
import com.jeeklee.loft.world.domain.model.TestFloorMaps;
import com.jeeklee.loft.world.domain.model.WorldPoint;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class MovementValidatorTest {

    private static final Instant T0 = Instant.parse("2026-11-04T12:00:00Z");

    private final FloorMap map = TestFloorMaps.hall();
    private final MovementValidator validator = new MovementValidator(MovementRules.defaults());

    private MoveVerdict check(WorldPoint from, WorldPoint to, Duration elapsed) {
        return validator.check(map, from, T0, to, T0.plus(elapsed));
    }

    @Test
    void defaultsAreFourTilesPerSecondWithTwentyPercentSlack() {
        MovementRules rules = MovementRules.defaults();
        assertThat(rules.pixelsPerSecond()).isEqualTo(128);
        assertThat(rules.slack()).isEqualTo(1.2);
        // 1 s: 128 * 1.2 + jitter allowance
        assertThat(rules.allowedDistance(Duration.ofSeconds(1))).isEqualTo(153.6 + rules.jitterAllowancePx());
    }

    @Test
    void acceptsAMoveWithinSpeedIncludingDiagonal() {
        assertThat(check(new WorldPoint(48, 48), new WorldPoint(48, 198), Duration.ofSeconds(1)))
                .isEqualTo(MoveVerdict.ACCEPTED);
        assertThat(check(new WorldPoint(48, 48), new WorldPoint(140, 100), Duration.ofSeconds(1)))
                .isEqualTo(MoveVerdict.ACCEPTED);
        // The exact diagonal (48,48)->(140,140) crosses the grid corner (128,128) next to the blocked cell (3, 4).
        assertThat(check(new WorldPoint(48, 48), new WorldPoint(140, 140), Duration.ofSeconds(1)))
                .isEqualTo(MoveVerdict.BLOCKED);
    }

    @Test
    void rejectsAMoveFasterThanSpeedPlusSlack() {
        assertThat(check(new WorldPoint(48, 48), new WorldPoint(48, 248), Duration.ofSeconds(1)))
                .isEqualTo(MoveVerdict.TOO_FAST);
        assertThat(check(new WorldPoint(48, 48), new WorldPoint(48, 48 + 40), Duration.ofMillis(50)))
                .isEqualTo(MoveVerdict.TOO_FAST);
    }

    @Test
    void rejectsATeleport() {
        assertThat(check(new WorldPoint(48, 48), new WorldPoint(48, 240), Duration.ZERO))
                .isEqualTo(MoveVerdict.TOO_FAST);
    }

    @Test
    void acceptsStandingStillWithNoElapsedTime() {
        assertThat(check(new WorldPoint(48, 48), new WorldPoint(48, 48), Duration.ZERO))
                .isEqualTo(MoveVerdict.ACCEPTED);
    }

    @Test
    void rejectsABlockedTarget() {
        assertThat(check(new WorldPoint(144, 48), new WorldPoint(176, 48), Duration.ofSeconds(1)))
                .isEqualTo(MoveVerdict.BLOCKED);
    }

    @Test
    void rejectsAPathThroughAWall() {
        // Both ends walkable, but the straight line crosses column 5.
        assertThat(check(new WorldPoint(150, 48), new WorldPoint(200, 48), Duration.ofSeconds(1)))
                .isEqualTo(MoveVerdict.BLOCKED);
    }

    @Test
    void leavingABlockedStartCellIsAllowed() {
        // Seats can sit on a blocked cell; standing up and walking away from it must work.
        assertThat(check(new WorldPoint(112, 144), new WorldPoint(80, 144), Duration.ofSeconds(1)))
                .isEqualTo(MoveVerdict.ACCEPTED);
    }

    @Test
    void rejectsCrossingAThinWallBetweenTwoWalkableCells() {
        assertThat(check(new WorldPoint(240, 48), new WorldPoint(272, 48), Duration.ofSeconds(1)))
                .isEqualTo(MoveVerdict.BLOCKED);
        // Below the strip the same step is free.
        assertThat(check(new WorldPoint(240, 112), new WorldPoint(272, 112), Duration.ofSeconds(1)))
                .isEqualTo(MoveVerdict.ACCEPTED);
    }

    @Test
    void rejectsSqueezingDiagonallyBetweenTwoBlocksThatTouchAtACorner() {
        // Cells (8, 6) and (9, 7) are walkable; (9, 6) and (8, 7) are blocked and meet at (288, 224), a point in
        // neither half-open rect, so only the corner rule of the cell traversal catches it.
        assertThat(check(new WorldPoint(272, 208), new WorldPoint(304, 240), Duration.ofSeconds(1)))
                .isEqualTo(MoveVerdict.BLOCKED);
    }

    @Test
    void walksAlongAWallWithoutTouchingIt() {
        // Right edge of the column-5 wall is x = 192 (exclusive): walking down x = 192 is fine.
        assertThat(check(new WorldPoint(192, 20), new WorldPoint(192, 150), Duration.ofSeconds(1)))
                .isEqualTo(MoveVerdict.ACCEPTED);
    }

    @Test
    void rejectsOutOfBounds() {
        assertThat(check(new WorldPoint(10, 48), new WorldPoint(-1, 48), Duration.ofSeconds(1)))
                .isEqualTo(MoveVerdict.OUT_OF_BOUNDS);
        assertThat(check(new WorldPoint(300, 240), new WorldPoint(320, 240), Duration.ofSeconds(1)))
                .isEqualTo(MoveVerdict.OUT_OF_BOUNDS);
        assertThat(check(new WorldPoint(300, 240), new WorldPoint(300, 256), Duration.ofSeconds(1)))
                .isEqualTo(MoveVerdict.OUT_OF_BOUNDS);
    }
}
