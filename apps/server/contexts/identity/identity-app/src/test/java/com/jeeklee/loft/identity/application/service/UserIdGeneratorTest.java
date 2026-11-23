package com.jeeklee.loft.identity.application.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.identity.application.support.FixedRandom;
import com.jeeklee.loft.identity.domain.model.user.UserId;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class UserIdGeneratorTest {

    private static final Instant T0 = Instant.parse("2026-11-04T09:00:00.123Z");

    private static UserId generateAt(Instant at, long random) {
        return new UserIdGenerator(Clock.fixed(at, ZoneOffset.UTC), new FixedRandom(random)).next();
    }

    @Test
    void isUuidVersion7WithRfcVariant() {
        UUID uuid = UUID.fromString(generateAt(T0, -1L).value());

        assertThat(uuid.version()).isEqualTo(7);
        assertThat(uuid.variant()).isEqualTo(2);
    }

    @Test
    void embedsTheClockMillisInTheTopFortyEightBits() {
        UUID uuid = UUID.fromString(generateAt(T0, 0L).value());

        assertThat(uuid.getMostSignificantBits() >>> 16).isEqualTo(T0.toEpochMilli());
    }

    @Test
    void isTimeOrdered() {
        // A larger random part at the earlier time must not reorder ids across milliseconds.
        String earlier = generateAt(T0, -1L).value();
        String later = generateAt(T0.plusMillis(1), 0L).value();

        assertThat(earlier).isLessThan(later);
    }

    @Test
    void isLowercaseCanonicalForm() {
        assertThat(generateAt(T0, -1L).value())
                .matches("[0-9a-f]{8}-[0-9a-f]{4}-7[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}");
    }
}
