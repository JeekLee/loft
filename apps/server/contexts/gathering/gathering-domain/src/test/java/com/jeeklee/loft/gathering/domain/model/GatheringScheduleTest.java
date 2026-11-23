package com.jeeklee.loft.gathering.domain.model;

import com.jeeklee.loft.gathering.domain.model.gathering.GatheringSchedule;

import static org.assertj.core.api.Assertions.*;

import java.time.*;
import org.junit.jupiter.api.Test;

class GatheringScheduleTest {
    @Test
    void midnightCrossesToNextKoreanDay() {
        var schedule = GatheringSchedule.form(LocalDate.of(2026, 11, 19), "22:00", "00:00");
        assertThat(schedule.startsAt()).isEqualTo(Instant.parse("2026-11-19T13:00:00Z"));
        assertThat(schedule.endsAt()).isEqualTo(Instant.parse("2026-11-19T15:00:00Z"));
    }

    @Test
    void currentMinuteIsAllowedButPastMinuteIsNot() {
        var now = Instant.parse("2026-11-19T13:00:45Z");
        GatheringSchedule.form(LocalDate.of(2026, 11, 19), "22:00", "23:00").validateStart(now);
        assertThatThrownBy(() -> GatheringSchedule.form(LocalDate.of(2026, 11, 19), "21:59", "23:00")
                        .validateStart(now))
                .hasMessageContaining("지났");
    }
}
