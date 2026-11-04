package com.jeeklee.loft.world.domain.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class MoveBudgetTest {

    private static final Instant T0 = Instant.parse("2026-11-04T12:00:00Z");
    private static final MovementRules RULES = MovementRules.defaults();

    @Test
    void defaultsAreFourTilesPerSecondPlusTwentyPercentWithHalfASecondBurst() {
        assertThat(RULES.pixelsPerSecond()).isEqualTo(128);
        assertThat(RULES.refillPerSecond()).isCloseTo(153.6, within(1e-9));
        assertThat(RULES.capacity()).isCloseTo(76.8, within(1e-9));
    }

    @Test
    void refillsAtTheRateUpToTheCapacityOnly() {
        MoveBudget empty = MoveBudget.empty(T0);

        assertThat(empty.refilledAt(T0.plusMillis(100), RULES).available()).isCloseTo(15.36, within(1e-9));
        assertThat(empty.refilledAt(T0.plusMillis(500), RULES).available()).isCloseTo(76.8, within(1e-9));
        // Idle time never banks more than one burst.
        assertThat(empty.refilledAt(T0.plus(Duration.ofSeconds(60)), RULES).available())
                .isCloseTo(76.8, within(1e-9));
    }

    @Test
    void aClockGoingBackwardsRefillsNothing() {
        MoveBudget budget = new MoveBudget(10, T0);

        MoveBudget later = budget.refilledAt(T0.minusSeconds(5), RULES);

        assertThat(later.available()).isEqualTo(10);
        assertThat(later.at()).isEqualTo(T0);
    }

    @Test
    void coversExactlyTheAvailableDistanceAndSpendingSubtracts() {
        MoveBudget budget = new MoveBudget(20, T0);

        assertThat(budget.covers(20)).isTrue();
        assertThat(budget.covers(20.0001)).isFalse();
        assertThat(budget.spend(20).available()).isZero();
        assertThat(budget.spend(5).spend(5).available()).isEqualTo(10);
    }
}
