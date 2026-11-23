package com.jeeklee.loft.moderation.application.service;

import com.jeeklee.loft.moderation.domain.model.report.ReportId;
import java.security.SecureRandom;
import java.time.Clock;
import java.util.UUID;
import java.util.random.RandomGenerator;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/** New {@link ReportId}s as UUID v7 (RFC 9562): 48-bit Unix millis from the clock, then random bits. */
@Component
public class ReportIdGenerator {

    private static final long VERSION_7 = 0x7000L;
    private static final long RAND_A_MASK = 0x0FFFL;
    private static final long VARIANT_RFC = 0x8000_0000_0000_0000L;
    private static final long RAND_B_MASK = 0x3FFF_FFFF_FFFF_FFFFL;

    private final Clock clock;
    private final RandomGenerator random;

    @Autowired
    public ReportIdGenerator(Clock clock) {
        this(clock, new SecureRandom());
    }

    ReportIdGenerator(Clock clock, RandomGenerator random) {
        this.clock = clock;
        this.random = random;
    }

    public ReportId next() {
        long millis = clock.millis();
        long msb = (millis << 16) | VERSION_7 | (random.nextLong() & RAND_A_MASK);
        long lsb = VARIANT_RFC | (random.nextLong() & RAND_B_MASK);
        return ReportId.of(new UUID(msb, lsb));
    }
}
