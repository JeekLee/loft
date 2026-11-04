package com.jeeklee.loft.studio.application.service;

import com.jeeklee.loft.studio.application.port.StudioRandomPort;
import com.jeeklee.loft.studio.domain.model.ApplicationId;
import com.jeeklee.loft.studio.domain.model.NoticeId;
import com.jeeklee.loft.studio.domain.model.StudioId;
import java.time.Clock;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** New studio, application and notice ids as UUID v7 (RFC 9562): 48-bit Unix millis, then random bits. */
@Component
public class StudioIdGenerator {

    private static final long VERSION_7 = 0x7000L;
    private static final long RAND_A_MASK = 0x0FFFL;
    private static final long VARIANT_RFC = 0x8000_0000_0000_0000L;
    private static final long RAND_B_MASK = 0x3FFF_FFFF_FFFF_FFFFL;

    private final Clock clock;
    private final StudioRandomPort random;

    public StudioIdGenerator(Clock clock, StudioRandomPort random) {
        this.clock = clock;
        this.random = random;
    }

    public StudioId nextStudioId() {
        return new StudioId(next());
    }

    public ApplicationId nextApplicationId() {
        return new ApplicationId(next());
    }

    public NoticeId nextNoticeId() {
        return new NoticeId(next());
    }

    private String next() {
        long millis = clock.millis();
        long msb = (millis << 16) | VERSION_7 | (random.nextLong() & RAND_A_MASK);
        long lsb = VARIANT_RFC | (random.nextLong() & RAND_B_MASK);
        return new UUID(msb, lsb).toString();
    }
}
