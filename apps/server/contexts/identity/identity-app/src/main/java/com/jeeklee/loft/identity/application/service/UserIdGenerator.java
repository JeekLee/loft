package com.jeeklee.loft.identity.application.service;

import com.jeeklee.loft.identity.application.port.RandomPort;
import com.jeeklee.loft.identity.domain.model.user.UserId;
import java.time.Clock;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** New {@link UserId}s as UUID v7 (RFC 9562): 48-bit Unix millis from the clock, then random bits. */
@Component
public class UserIdGenerator {

    private static final long VERSION_7 = 0x7000L;
    private static final long RAND_A_MASK = 0x0FFFL;
    private static final long VARIANT_RFC = 0x8000_0000_0000_0000L;
    private static final long RAND_B_MASK = 0x3FFF_FFFF_FFFF_FFFFL;

    private final Clock clock;
    private final RandomPort random;

    public UserIdGenerator(Clock clock, RandomPort random) {
        this.clock = clock;
        this.random = random;
    }

    public UserId next() {
        long millis = clock.millis();
        long msb = (millis << 16) | VERSION_7 | (random.nextLong() & RAND_A_MASK);
        long lsb = VARIANT_RFC | (random.nextLong() & RAND_B_MASK);
        return new UserId(new UUID(msb, lsb).toString());
    }
}
